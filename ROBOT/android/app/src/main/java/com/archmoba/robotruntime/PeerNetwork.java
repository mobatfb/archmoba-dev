package com.archmoba.robotruntime;

import android.content.Context;
import android.net.nsd.*;
import org.json.*;
import java.net.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;

final class PeerNetwork {
    static final String TYPE="_archrobot._tcp.";
    static final int MAGIC=0x52425431;
    final NsdManager nsd; final Supplier<ReleaseStore.Bundle> provider; final Runnable found;
    final Map<String,InetSocketAddress> peers=new ConcurrentHashMap<>();
    final ExecutorService workers=Executors.newFixedThreadPool(3);
    final ArrayDeque<NsdServiceInfo> queue=new ArrayDeque<>();
    volatile boolean running=false; boolean resolving=false;
    ServerSocket server; NsdManager.DiscoveryListener discovery; NsdManager.RegistrationListener registration; volatile String ownName="";
    PeerNetwork(Context context,Supplier<ReleaseStore.Bundle> p,Runnable f){nsd=(NsdManager)context.getSystemService(Context.NSD_SERVICE);provider=p;found=f;}
    static boolean local(InetAddress a){return a!=null&&(a.isSiteLocalAddress()||a.isLinkLocalAddress()||a.isLoopbackAddress());}
    synchronized void start()throws IOException{
        if(running)return;if(nsd==null)throw new IOException("NSD no disponible");
        server=new ServerSocket(0);running=true;
        NsdServiceInfo svc=new NsdServiceInfo();svc.setServiceName("Robot-"+UUID.randomUUID().toString().substring(0,8));svc.setServiceType(TYPE);svc.setPort(server.getLocalPort());ownName=svc.getServiceName();
        registration=new NsdManager.RegistrationListener(){
            public void onServiceRegistered(NsdServiceInfo info){ownName=info.getServiceName();}
            public void onRegistrationFailed(NsdServiceInfo i,int e){}
            public void onServiceUnregistered(NsdServiceInfo i){}
            public void onUnregistrationFailed(NsdServiceInfo i,int e){}
        };
        discovery=new NsdManager.DiscoveryListener(){
            public void onDiscoveryStarted(String t){}
            public void onStartDiscoveryFailed(String t,int e){}
            public void onStopDiscoveryFailed(String t,int e){}
            public void onDiscoveryStopped(String t){}
            public void onServiceFound(NsdServiceInfo i){if(running&&!i.getServiceName().equals(ownName))enqueue(i);}
            public void onServiceLost(NsdServiceInfo i){peers.remove(i.getServiceName());}
        };
        try{nsd.registerService(svc,NsdManager.PROTOCOL_DNS_SD,registration);nsd.discoverServices(TYPE,NsdManager.PROTOCOL_DNS_SD,discovery);workers.execute(this::accept);}catch(RuntimeException e){stop();throw new IOException("No se pudo iniciar comunidad",e);}
    }
    synchronized void enqueue(NsdServiceInfo i){if(!running||queue.size()>=32)return;queue.add(i);resolveNext();}
    synchronized void resolveNext(){
        if(!running||resolving||queue.isEmpty())return;NsdServiceInfo info=queue.remove();resolving=true;
        try{nsd.resolveService(info,new NsdManager.ResolveListener(){
            public void onResolveFailed(NsdServiceInfo i,int error){done();}
            public void onServiceResolved(NsdServiceInfo i){if(running&&local(i.getHost())&&i.getPort()>0&&!i.getServiceName().equals(ownName)&&peers.size()<64){peers.put(i.getServiceName(),new InetSocketAddress(i.getHost(),i.getPort()));found.run();}done();}
            void done(){synchronized(PeerNetwork.this){resolving=false;resolveNext();}}
        });}catch(RuntimeException e){resolving=false;}
    }
    void accept(){
        while(running){try{Socket socket=server.accept();if(!local(socket.getInetAddress())){socket.close();continue;}socket.setSoTimeout(2500);
            try(Socket s=socket;DataInputStream in=new DataInputStream(s.getInputStream());DataOutputStream out=new DataOutputStream(s.getOutputStream())){
                if(!running||in.readInt()!=MAGIC)continue;ReleaseStore.Bundle b=provider.get();if(b==null){out.writeInt(0);out.flush();continue;}
                out.writeInt(b.manifest.length);out.write(b.manifest);out.writeInt(b.html.length);out.write(b.html);out.flush();
            }catch(IOException ignored){}
        }catch(IOException e){if(!running)break;}}
    }
    List<ReleaseStore.Bundle> candidates(ReleaseStore store){
        List<ReleaseStore.Bundle> result=new ArrayList<>();if(!running)return result;int checked=0;
        for(InetSocketAddress a:new ArrayList<>(peers.values())){
            if(!running||checked++>=12)break;if(!local(a.getAddress()))continue;
            try(Socket s=new Socket()){
                s.connect(a,2000);s.setSoTimeout(5000);DataOutputStream out=new DataOutputStream(s.getOutputStream());out.writeInt(MAGIC);out.flush();DataInputStream in=new DataInputStream(s.getInputStream());int n=in.readInt();if(n<=0||n>ReleaseStore.MANIFEST_LIMIT)continue;
                byte[] m=new byte[n];in.readFully(m);store.verifyManifest(m);int h=in.readInt();if(h<=0||h>ReleaseStore.BRAIN_LIMIT)continue;byte[] html=new byte[h];in.readFully(html);result.add(store.verify(m,html));
            }catch(Exception ignored){}
        }return result;
    }
    JSONArray snapshot(){JSONArray a=new JSONArray();for(String name:peers.keySet())a.put(name);return a;}
    synchronized void stop(){
        running=false;try{if(discovery!=null)nsd.stopServiceDiscovery(discovery);}catch(Exception ignored){}try{if(registration!=null)nsd.unregisterService(registration);}catch(Exception ignored){}try{if(server!=null)server.close();}catch(Exception ignored){}discovery=null;registration=null;queue.clear();peers.clear();resolving=false;
    }
    void close(){stop();workers.shutdownNow();}
}
