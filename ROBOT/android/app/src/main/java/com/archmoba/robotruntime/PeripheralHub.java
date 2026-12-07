package com.archmoba.robotruntime;
import android.Manifest;
import android.bluetooth.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.hardware.usb.*;
import android.os.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

/** Bounded, asynchronous transport for owner-approved, read-only peripheral diagnostics.
 * No motor, raw write or arbitrary network command is accepted.
 */
final class PeripheralHub {
    private final Context c;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final SharedPreferences prefs;
    private volatile boolean active=false,busy=false;
    private volatile long generation=0;
    private volatile JSONObject result=new JSONObject();
    private long last=0;
    PeripheralHub(Context c){this.c=c;prefs=c.getSharedPreferences("peripheral-owner",Context.MODE_PRIVATE);}
    void active(boolean enabled){if(active!=enabled){active=enabled;generation++;if(!enabled)result=new JSONObject();}}
    private static JSONObject obj(Object... pairs){JSONObject j=new JSONObject();try{for(int i=0;i<pairs.length;i+=2)j.put((String)pairs[i],pairs[i+1]);}catch(Exception ignored){}return j;}
    private boolean bluetoothAllowed(){return Build.VERSION.SDK_INT<31||c.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)==PackageManager.PERMISSION_GRANTED;}
    JSONObject inventory(){
        JSONArray bt=new JSONArray(),usb=new JSONArray();boolean radio=false;
        try{BluetoothManager m=c.getSystemService(BluetoothManager.class);BluetoothAdapter a=m==null?null:m.getAdapter();if(a!=null&&bluetoothAllowed()){radio=a.isEnabled();for(BluetoothDevice d:a.getBondedDevices())bt.put(obj("name",d.getName(),"address",d.getAddress(),"type",d.getType()));}}catch(Exception ignored){}
        try{UsbManager m=c.getSystemService(UsbManager.class);if(m!=null)for(UsbDevice d:m.getDeviceList().values())usb.put(obj("id",d.getDeviceName(),"vendor",d.getVendorId(),"product",d.getProductId(),"permission",m.hasPermission(d)));}catch(Exception ignored){}
        return obj("bluetoothEnabled",radio,"bonded",bt,"usb",usb,"wifi",network(),"result",result);
    }
    private JSONObject network(){
        try{android.net.ConnectivityManager cm=c.getSystemService(android.net.ConnectivityManager.class);android.net.Network n=cm.getActiveNetwork();android.net.NetworkCapabilities cap=cm.getNetworkCapabilities(n);return obj("connected",cap!=null,"wifi",cap!=null&&cap.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI),"internet",cap!=null&&cap.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED));}catch(Exception e){return obj("connected",false);}
    }
    synchronized JSONObject request(JSONObject arg){
        if(!active||busy||SystemClock.elapsedRealtime()-last<2000)return obj("ok",false,"error","Transporte ocupado o en pausa");
        final String kind=arg.optString("transport"),id=arg.optString("id");if(id.length()>180||!Arrays.asList("usb","ble","wifi").contains(kind))return obj("ok",false,"error","Adaptador inválido");
        final long ticket=generation;busy=true;last=SystemClock.elapsedRealtime();result=obj("ok",true,"pending",true);
        worker.execute(()->{JSONObject next;try{
            if(ticket!=generation||!active)throw new IOException("En pausa");
            if("usb".equals(kind))next=usb(id);
            else if("ble".equals(kind))next=ble(id,ticket);
            else next=wifi(id);
        }catch(Exception e){next=obj("ok",false,"error","Dispositivo no disponible o no autorizado");}
        synchronized(this){if(ticket==generation)result=next;busy=false;}});
        return result;
    }
    private JSONObject usb(String id)throws Exception{
        UsbManager manager=c.getSystemService(UsbManager.class);UsbDevice d=manager.getDeviceList().get(id);
        if(d==null||!manager.hasPermission(d))throw new IOException("Permiso USB de Android requerido");
        UsbDeviceConnection conn=manager.openDevice(d);if(conn==null)throw new IOException("USB");
        try{byte[] descriptor=conn.getRawDescriptors();JSONArray interfaces=new JSONArray();for(int i=0;i<d.getInterfaceCount();i++){UsbInterface f=d.getInterface(i);JSONArray ep=new JSONArray();for(int k=0;k<f.getEndpointCount();k++){UsbEndpoint e=f.getEndpoint(k);ep.put(obj("address",e.getAddress(),"direction",e.getDirection(),"type",e.getType(),"packet",e.getMaxPacketSize()));}interfaces.put(obj("class",f.getInterfaceClass(),"endpoints",ep));}
            return obj("ok",true,"vendor",d.getVendorId(),"product",d.getProductId(),"descriptorBytes",descriptor==null?0:descriptor.length,"interfaces",interfaces);
        }finally{conn.close();}
    }
    private JSONObject ble(String id,long ticket)throws Exception{
        if(!bluetoothAllowed()||!BluetoothAdapter.checkBluetoothAddress(id))throw new IOException("Bluetooth");
        BluetoothManager manager=c.getSystemService(BluetoothManager.class);BluetoothAdapter a=manager.getAdapter();BluetoothDevice selected=null;
        for(BluetoothDevice d:a.getBondedDevices())if(id.equalsIgnoreCase(d.getAddress())){selected=d;break;}
        if(selected==null)throw new IOException("Dispositivo no emparejado");
        // Only inspect GATT services on an already paired device; no characteristic writes.
        CountDownLatch done=new CountDownLatch(1);JSONArray services=new JSONArray();boolean[] success={false};
        BluetoothGattCallback cb=new BluetoothGattCallback(){
            @Override public void onConnectionStateChange(BluetoothGatt g,int status,int state){if(status==BluetoothGatt.GATT_SUCCESS&&state==BluetoothProfile.STATE_CONNECTED&&ticket==generation&&active){try{if(!g.discoverServices())done.countDown();}catch(Exception e){done.countDown();}}else done.countDown();}
            @Override public void onServicesDiscovered(BluetoothGatt g,int status){if(status==BluetoothGatt.GATT_SUCCESS&&ticket==generation&&active){for(BluetoothGattService s:g.getServices()){JSONArray cs=new JSONArray();for(BluetoothGattCharacteristic ch:s.getCharacteristics())cs.put(obj("uuid",ch.getUuid().toString(),"properties",ch.getProperties()));services.put(obj("uuid",s.getUuid().toString(),"characteristics",cs));}success[0]=true;}done.countDown();}
        };
        BluetoothGatt g=selected.connectGatt(c,false,cb,BluetoothDevice.TRANSPORT_LE);if(g==null)throw new IOException("BLE");
        try{if(!done.await(8,TimeUnit.SECONDS)||!success[0])throw new IOException("BLE timeout");return obj("ok",true,"services",services);}
        finally{try{g.disconnect();}finally{g.close();}}
    }
    private JSONObject wifi(String id)throws Exception{
        // Fixed owner-local endpoint, read-only HTTPS. No discovery scans, arbitrary ports or traffic to strangers.
        String endpoint=prefs.getString("httpsEndpoint","");if(endpoint.isEmpty()||!endpoint.equals(id))throw new IOException("Endpoint no autorizado");
        URI uri=new URI(endpoint);if(!"https".equals(uri.getScheme())||uri.getHost()==null||uri.getUserInfo()!=null||uri.getFragment()!=null||uri.getRawQuery()!=null||!"/status".equals(uri.getPath()))throw new IOException("URL");
        javax.net.ssl.HttpsURLConnection connection=(javax.net.ssl.HttpsURLConnection)uri.toURL().openConnection();connection.setInstanceFollowRedirects(false);connection.setConnectTimeout(3000);connection.setReadTimeout(3000);
        try{if(connection.getResponseCode()!=200)throw new IOException("HTTPS");return obj("ok",true,"status",new JSONObject(new String(ReleaseStore.read(connection.getInputStream(),16384),java.nio.charset.StandardCharsets.UTF_8)));}
        finally{connection.disconnect();}
    }
}
