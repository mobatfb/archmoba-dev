package com.archmoba.robotruntime;
import android.app.*;
import android.content.*;
import android.hardware.usb.*;
import android.os.*;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

/** Discovers attached USB devices, learns verified capabilities, and runs bounded operations.
 * An unknown serial protocol is never guessed or flashed. Consent is per attachment.
 */
final class DeviceDiscovery {
    private final Context c;
    private final UsbManager usb;
    private final ScheduledThreadPoolExecutor worker=new ScheduledThreadPoolExecutor(1);
    private final Map<String,Long> tried=new HashMap<>();
    private final Map<String,JSONObject> learned=new HashMap<>();
    private final Set<String> asked=new HashSet<>(),approved=new HashSet<>(),denied=new HashSet<>();
    private volatile JSONObject inventory=new JSONObject(),result=new JSONObject();
    private volatile boolean active=false;
    private volatile long generation=0;
    private boolean busy=false,prompt=false;
    private long lastScan=0,lastCall=0;
    // Serial state is owned by the worker.
    private SerialLink link;
    private UsbDevice opened;
    private DeviceProfile profile;
    private JSONObject description;
    private long sequence=0;
    private ScheduledFuture<?> idle;
    DeviceDiscovery(Context c){this.c=c.getApplicationContext();usb=c.getSystemService(UsbManager.class);worker.setRemoveOnCancelPolicy(true);}
    private static JSONObject obj(Object... args){JSONObject j=new JSONObject();try{for(int i=0;i<args.length;i+=2)j.put((String)args[i],args[i+1]);}catch(Exception ignored){}return j;}
    private static String driverId(UsbDevice d){return DeviceProfile.id(d.getVendorId(),d.getProductId());}
    private static String fingerprint(UsbDevice d){return d.getDeviceName()+":"+d.getDeviceId()+":"+driverId(d);}
    private Map<String,UsbDevice> devices(){try{return usb==null?Collections.emptyMap():usb.getDeviceList();}catch(RuntimeException e){return Collections.emptyMap();}}
    synchronized void active(boolean enabled){if(active==enabled)return;active=enabled;generation++;lastScan=0;if(!enabled){result=new JSONObject();worker.execute(this::closeLink);}}
    private boolean unlocked(){PowerManager pm=c.getSystemService(PowerManager.class);KeyguardManager kg=c.getSystemService(KeyguardManager.class);return pm!=null&&pm.isInteractive()&&(kg==null||!kg.isKeyguardLocked());}
    private boolean resting(){return BrainFaceState.voiceBlocked(BrainFaceState.read(c.getSharedPreferences("launcher-face",Context.MODE_PRIVATE)));}
    private synchronized boolean allowed(UsbDevice d,long ticket){
        UsbDevice current=devices().get(d.getDeviceName());
        return active&&ticket==generation&&current!=null&&fingerprint(current).equals(fingerprint(d))&&approved.contains(fingerprint(d))&&usb.hasPermission(current)&&unlocked()&&!resting()&&!CompanionEnergy.low(c);
    }
    JSONObject status(){return obj("inventory",inventory,"result",result);}
    synchronized void scan(){
        if(!active)return;
        long now=SystemClock.elapsedRealtime();if(lastScan!=0&&now-lastScan<5000)return;lastScan=now;
        JSONArray items=new JSONArray();Set<String> present=new HashSet<>();UsbDevice candidate=null;
        for(UsbDevice d:devices().values()){
            if(items.length()>=16)break;
            String fp=fingerprint(d),kind=SerialLink.kind(d);present.add(fp);
            boolean permission=usb.hasPermission(d);JSONObject known=learned.get(fp);
            JSONArray interfaces=new JSONArray();for(int i=0;i<Math.min(16,d.getInterfaceCount());i++){UsbInterface v=d.getInterface(i);interfaces.put(obj("class",v.getInterfaceClass(),"subclass",v.getInterfaceSubclass(),"protocol",v.getInterfaceProtocol()));}
            items.put(obj("id",d.getDeviceName(),"vendor",d.getVendorId(),"product",d.getProductId(),"driver",driverId(d),"transport",kind,"permission",permission,"approved",approved.contains(fp),"verified",known!=null,"description",known==null?JSONObject.NULL:known,"interfaces",interfaces));
            if(candidate==null&&!busy&&!kind.isEmpty()&&permission&&approved.contains(fp)&&known==null&&now-tried.getOrDefault(fp,-60000L)>=60000)candidate=d;
        }
        asked.retainAll(present);approved.retainAll(present);denied.retainAll(present);tried.keySet().retainAll(present);learned.keySet().retainAll(present);
        inventory=obj("devices",items,"time",System.currentTimeMillis());
        if(candidate!=null){tried.put(fingerprint(candidate),now);startDiscovery(candidate);}
    }
    /** Android permission followed by explicit serial-link consent; no new menu. */
    synchronized void consent(Activity activity){
        if(!active||prompt||activity.isFinishing()||activity.isDestroyed()||!activity.hasWindowFocus())return;
        for(UsbDevice d:devices().values()){
            if(SerialLink.kind(d).isEmpty())continue;
            String fp=fingerprint(d);if(approved.contains(fp)||denied.contains(fp))continue;
            if(!usb.hasPermission(d)){
                if(!asked.add(fp))continue;
                Intent callback=new Intent("com.archmoba.robotruntime.DEVICE_USB_PERMISSION").setPackage(c.getPackageName());
                try{usb.requestPermission(d,PendingIntent.getBroadcast(c,d.getDeviceId(),callback,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_MUTABLE));}catch(RuntimeException e){denied.add(fp);}return;
            }
            prompt=true;
            new AlertDialog.Builder(activity).setTitle("Nuevo dispositivo USB")
                .setMessage("FUTUREO detectó "+driverId(d)+". Autorizar comunicación serie para identificar funciones, consultar sensores y controlar indicadores compatibles. Abrir el puerto puede reiniciar la placa. No instalará firmware ni enviará órdenes arbitrarias.")
                .setPositiveButton("Autorizar",(dialog,w)->{synchronized(this){UsbDevice live=devices().get(d.getDeviceName());if(live!=null&&fingerprint(live).equals(fp)){approved.add(fp);lastScan=0;}}})
                .setNegativeButton("No permitir",(dialog,w)->{synchronized(this){denied.add(fp);}})
                .setOnDismissListener(dialog->{synchronized(this){prompt=false;}}).show();
            return;
        }
    }
    private void startDiscovery(UsbDevice d){
        busy=true;final long ticket=generation;
        worker.execute(()->{
            JSONObject next;
            try{ensure(d,ticket);next=obj("ok",true,"device",d.getDeviceName(),"description",description,"driver",driverId(d));}
            catch(Exception e){closeLink();next=obj("ok",false,"device",d.getDeviceName(),"driver",driverId(d),"error","Protocolo desconocido o no disponible");}
            synchronized(this){if(ticket==generation){try{next.put("completedAt",System.currentTimeMillis());}catch(JSONException ignored){}result=next;}busy=false;lastScan=0;}
        });
    }
    synchronized JSONObject execute(JSONObject arg){
        String id=arg.optString("id"),op=arg.optString("operation");int value=arg.optInt("value",-1);
        if(!"sensor.read".equals(op)&&!"indicator.set".equals(op))return obj("ok",false,"error","Operación fuera del contrato");
        if("indicator.set".equals(op)&&value!=0&&value!=1)return obj("ok",false,"error","Valor de indicador inválido");
        UsbDevice d=devices().get(id);long ticket=generation,now=SystemClock.elapsedRealtime();
        if(d==null||!allowed(d,ticket)||busy||now-lastCall<1500||!learned.containsKey(fingerprint(d)))return obj("ok",false,"error","Dispositivo no verificado, ocupado o no autorizado");
        busy=true;lastCall=now;result=obj("ok",true,"pending",true,"device",id);
        worker.execute(()->{
            JSONObject next;
            try{
                ensure(d,ticket);
                if(!allowed(d,ticket)||!DeviceProfile.supports(description,op))throw new IOException("Operation unavailable");
                if(profile!=null){
                    String command=profile.command(op,value);if(command==null)throw new IOException("Missing command");
                    link.sendLine(command);String reply=link.readLine(1600);
                    if(reply==null||!reply.startsWith(profile.replyPrefix))throw new IOException("Unconfirmed reply");
                    next=obj("ok",true,"device",id,"operation",op,"reply",reply);
                }else{
                    long seq=++sequence;JSONObject command=obj("protocol",DeviceProfile.PROTOCOL,"seq",seq,"op",op);
                    if("indicator.set".equals(op))command.put("value",value);
                    link.sendLine(command.toString());JSONObject reply=readResponse(seq,1600);
                    next=obj("ok",reply.optBoolean("ok",false),"device",id,"operation",op,"reply",reply);
                }
                keepWarm();
            }catch(Exception e){closeLink();next=obj("ok",false,"device",id,"error","Operación no confirmada");}
            synchronized(this){if(ticket==generation){try{next.put("completedAt",System.currentTimeMillis());next.put("operation",op);}catch(JSONException ignored){}result=next;}busy=false;lastScan=0;}
        });return result;
    }
    private JSONObject readResponse(long seq,long timeout)throws Exception{
        long end=SystemClock.elapsedRealtime()+timeout;
        while(SystemClock.elapsedRealtime()<end){
            String line=link.readLine(Math.max(1,end-SystemClock.elapsedRealtime()));if(line==null)break;
            try{JSONObject j=new JSONObject(line);if(DeviceProfile.PROTOCOL.equals(j.optString("protocol"))&&j.optLong("seq",-1)==seq)return j;}catch(JSONException ignored){}
        }throw new IOException("No response");
    }
    private void ensure(UsbDevice d,long ticket)throws Exception{
        if(!allowed(d,ticket))throw new IOException("Not authorized");
        String kind=SerialLink.kind(d);if(kind.isEmpty())throw new IOException("No transport");
        if(link!=null&&opened!=null&&fingerprint(opened).equals(fingerprint(d))){keepWarm();return;}
        closeLink();
        SignedModules channel=null;SignedModules.Package pack=null;DeviceProfile selected=null;
        try{
            channel=new SignedModules(c);
            try{pack=channel.cached(driverId(d),"json",DeviceProfile.LIMIT);}catch(Exception e){pack=channel.refresh(driverId(d),"json",DeviceProfile.LIMIT);}
            selected=DeviceProfile.parse(new JSONObject(new String(pack.data,StandardCharsets.UTF_8)),d.getVendorId(),d.getProductId(),kind);
        }catch(Exception e){selected=null;}
        if(!allowed(d,ticket))throw new IOException("Paused");
        link=SerialLink.open(usb,d,selected==null?115200:selected.baud);opened=d;
        if(selected==null){
            // Listen only; no guessed bytes are sent to unknown firmware.
            long end=SystemClock.elapsedRealtime()+4000;
            while(SystemClock.elapsedRealtime()<end&&allowed(d,ticket)){
                String text=link.readLine(Math.max(1,end-SystemClock.elapsedRealtime()));if(text==null)break;
                try{description=DeviceProfile.describeSelf(new JSONObject(text));break;}catch(JSONException ignored){}
            }
            if(description==null)throw new IOException("No device description");
        }else{
            if(!allowed(d,ticket))throw new IOException("Paused");
            link.sendLine(selected.probe);String reply=link.readLine(2500);
            if(reply==null||!reply.startsWith(selected.probeReply))throw new IOException("Wrong firmware");
            channel.confirm(driverId(d),"json",DeviceProfile.LIMIT,pack);
            profile=selected;description=selected.describe();
        }
        if(!allowed(d,ticket))throw new IOException("Paused");
        synchronized(this){learned.put(fingerprint(d),description);lastScan=0;}
        // Persist capabilities, never permission or arbitrary instructions from a peripheral.
        try{JSONObject saved=obj("driver",driverId(d),"transport",kind,"description",description);PersonalStore.get(c).knowledge("hardware."+driverId(d),saved.toString());}catch(Exception ignored){}
        keepWarm();
    }
    private void keepWarm(){if(idle!=null)idle.cancel(false);idle=worker.schedule(this::closeLink,30000,TimeUnit.MILLISECONDS);}
    private void closeLink(){if(idle!=null){idle.cancel(false);idle=null;}if(link!=null){link.close();link=null;}opened=null;profile=null;description=null;}
}
