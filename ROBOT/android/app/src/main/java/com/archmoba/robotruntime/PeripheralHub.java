package com.archmoba.robotruntime;
import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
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
 * Motor pulses use a separate owner-approved fixed BLE protocol, never generic writes.
 */
final class PeripheralHub {
    private final Context c;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final SharedPreferences prefs;
    private volatile boolean active=false,busy=false;
    private volatile long generation=0;
    private volatile JSONObject result=new JSONObject();
    private long last=0;
    private static final UUID MOTOR_SERVICE=UUID.fromString("85010001-44a3-4e00-9988-29e3a2c10001"),MOTOR_STATUS=UUID.fromString("85010002-44a3-4e00-9988-29e3a2c10001"),MOTOR_PULSE=UUID.fromString("85010003-44a3-4e00-9988-29e3a2c10001");
    PeripheralHub(Context c){this.c=c;prefs=c.getSharedPreferences("peripheral-owner",Context.MODE_PRIVATE);}
    synchronized void active(boolean enabled){if(active!=enabled){active=enabled;generation++;if(!enabled)result=new JSONObject();}}
    JSONObject result(){return result;}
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
    private boolean promptOpen=false;
    private long lastPrompt=0;
    void authorize(Activity a,JSONObject arg){
        if(a.isFinishing()||a.isDestroyed()||!active||promptOpen||SystemClock.elapsedRealtime()-lastPrompt<3000)return;
        String kind=arg.optString("transport"),id=arg.optString("id");if(id.length()>180||id.isEmpty())return;
        if("usb".equals(kind)){
            UsbManager manager=c.getSystemService(UsbManager.class);UsbDevice device=manager==null?null:manager.getDeviceList().get(id);
            if(device==null||manager.hasPermission(device))return;
            String key="usbAsked:"+device.getVendorId()+":"+device.getProductId();if(prefs.getBoolean(key,false))return;
            lastPrompt=SystemClock.elapsedRealtime();prefs.edit().putBoolean(key,true).apply();
            Intent callback=new Intent("com.archmoba.robotruntime.USB_PERMISSION").setPackage(c.getPackageName());
            // Android's system permission dialog is required; results are read with hasPermission().
            try{manager.requestPermission(device,PendingIntent.getBroadcast(c,device.getDeviceId(),callback,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_MUTABLE));}catch(Exception e){prefs.edit().remove(key).apply();}
        }else if("motor-ble".equals(kind)){
            if(!BluetoothAdapter.checkBluetoothAddress(id)||!bluetoothAllowed()||id.equals(prefs.getString("motorDevice",""))||id.equals(prefs.getString("motorDenied","")))return;
            BluetoothDevice d=bonded(id);if(d==null)return;
            promptOpen=true;lastPrompt=SystemClock.elapsedRealtime();
            new AlertDialog.Builder(a).setTitle("Autorizar cuerpo físico").setMessage("Permitir pulsos breves de movimiento en el robot emparejado "+id+". Requiere firmware FUTUREO-MOTOR1, parada física y zona despejada. El control se suspende al pausar FUTUREO. No autorices otros dispositivos.")
                .setPositiveButton("Autorizar",(dialog,w)->prefs.edit().putString("motorDevice",id).apply())
                .setNegativeButton("No permitir",(dialog,w)->prefs.edit().putString("motorDenied",id).apply())
                .setOnDismissListener(dialog->promptOpen=false).show();
        }else if("wifi".equals(kind)){
            try{validateEndpoint(id);}catch(Exception e){return;}
            if(id.equals(prefs.getString("httpsEndpoint",""))||id.equals(prefs.getString("deniedEndpoint","")))return;
            promptOpen=true;lastPrompt=SystemClock.elapsedRealtime();
            new AlertDialog.Builder(a).setTitle("Autorizar dispositivo Wi-Fi").setMessage("FUTUREO podrá consultar el estado de este dispositivo por HTTPS, sin enviar recuerdos ni comandos:\\n"+id)
                .setPositiveButton("Autorizar",(d,w)->prefs.edit().putString("httpsEndpoint",id).apply())
                .setNegativeButton("No permitir",(d,w)->prefs.edit().putString("deniedEndpoint",id).apply())
                .setOnDismissListener(d->promptOpen=false).show();
        }
    }
    synchronized JSONObject request(JSONObject arg){
        if(!active||busy||SystemClock.elapsedRealtime()-last<2000)return obj("ok",false,"error","Transporte ocupado o en pausa");
        final String kind=arg.optString("transport"),id=arg.optString("id");if(id.length()>180||!Arrays.asList("usb","ble","wifi").contains(kind))return obj("ok",false,"error","Adaptador inválido");
        final long ticket=generation;busy=true;last=SystemClock.elapsedRealtime();result=obj("ok",true,"pending",true);
        worker.execute(()->{JSONObject next;try{
            if(ticket!=generation||!active)throw new IOException("En pausa");
            if("usb".equals(kind))next=usb(id);
            else if("ble".equals(kind))next=ble(id,ticket,arg.optString("service"),arg.optString("characteristic"));
            else next=wifi(id);
        }catch(Exception e){next=obj("ok",false,"error","Dispositivo no disponible o no autorizado");}
        synchronized(this){if(ticket==generation)result=next;busy=false;}});
        return result;
    }
    private BluetoothDevice bonded(String id){
        try{BluetoothManager m=c.getSystemService(BluetoothManager.class);BluetoothAdapter a=m==null?null:m.getAdapter();if(a!=null&&bluetoothAllowed())for(BluetoothDevice d:a.getBondedDevices())if(id.equalsIgnoreCase(d.getAddress()))return d;}catch(Exception ignored){}return null;
    }
    synchronized JSONObject motor(JSONObject arg){
        String id=prefs.getString("motorDevice","");
        int left=arg.optInt("left",1000),right=arg.optInt("right",1000),ms=arg.optInt("durationMs",0);
        if(!active||busy||id.isEmpty()||!id.equalsIgnoreCase(arg.optString("id",id))||!MotorProtocol.valid(left,right,ms)||SystemClock.elapsedRealtime()-last<3000)return obj("ok",false,"error","Movimiento no autorizado o fuera de límites");
        long ticket=generation;busy=true;last=SystemClock.elapsedRealtime();result=obj("ok",true,"pending",true,"kind","motor");
        worker.execute(()->{JSONObject next;try{next=motorPulse(id,left,right,ms,ticket);}catch(Exception ex){next=obj("ok",false,"error","No se confirmó movimiento");}
            synchronized(this){if(ticket==generation)result=next;busy=false;}
        });return result;
    }
    private boolean motorReady(long ticket){android.os.PowerManager p=c.getSystemService(android.os.PowerManager.class);android.app.KeyguardManager k=c.getSystemService(android.app.KeyguardManager.class);android.media.AudioManager audio=c.getSystemService(android.media.AudioManager.class);return ticket==generation&&active&&p!=null&&p.isInteractive()&&(k==null||!k.isKeyguardLocked())&&(audio==null||audio.getMode()==android.media.AudioManager.MODE_NORMAL)&&!BrainFaceState.voiceBlocked(BrainFaceState.read(c.getSharedPreferences("launcher-face",Context.MODE_PRIVATE)))&&!CompanionEnergy.low(c)&&bluetoothAllowed();}
    private JSONObject motorPulse(String id,int left,int right,int ms,long ticket)throws Exception{
        BluetoothDevice device=bonded(id);if(device==null||!motorReady(ticket))throw new IOException("Motor no autorizado");
        CountDownLatch done=new CountDownLatch(1);boolean[] acknowledged={false};byte[] packet=MotorProtocol.packet(left,right,ms);
        BluetoothGattCallback cb=new BluetoothGattCallback(){
            @Override public void onConnectionStateChange(BluetoothGatt g,int status,int state){if(status==BluetoothGatt.GATT_SUCCESS&&state==BluetoothProfile.STATE_CONNECTED&&motorReady(ticket)){try{if(g.discoverServices())return;}catch(Exception ignored){}}done.countDown();}
            @Override public void onServicesDiscovered(BluetoothGatt g,int status){
                if(status==BluetoothGatt.GATT_SUCCESS&&motorReady(ticket)){try{BluetoothGattService s=g.getService(MOTOR_SERVICE);BluetoothGattCharacteristic ch=s==null?null:s.getCharacteristic(MOTOR_STATUS);if(ch!=null&&(ch.getProperties()&BluetoothGattCharacteristic.PROPERTY_READ)!=0&&g.readCharacteristic(ch))return;}catch(Exception ignored){}}
                done.countDown();
            }
            private void ready(BluetoothGatt g,BluetoothGattCharacteristic ch,int status,byte[] data){
                if(status==BluetoothGatt.GATT_SUCCESS&&MOTOR_STATUS.equals(ch.getUuid())&&MotorProtocol.ready(data)&&motorReady(ticket)){
                    try{BluetoothGattService s=g.getService(MOTOR_SERVICE);BluetoothGattCharacteristic out=s==null?null:s.getCharacteristic(MOTOR_PULSE);
                        if(out!=null&&(out.getProperties()&BluetoothGattCharacteristic.PROPERTY_WRITE)!=0&&motorReady(ticket)){
                            // Require an acknowledged GATT write; firmware enforces its independent deadman and e-stop.
                            if(Build.VERSION.SDK_INT>=33){if(g.writeCharacteristic(out,packet,BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)==BluetoothStatusCodes.SUCCESS)return;}
                            else{out.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);out.setValue(packet);if(g.writeCharacteristic(out))return;}
                        }
                    }catch(Exception ignored){}
                }done.countDown();
            }
            @Override public void onCharacteristicRead(BluetoothGatt g,BluetoothGattCharacteristic ch,int status){ready(g,ch,status,ch.getValue());}
            @Override public void onCharacteristicRead(BluetoothGatt g,BluetoothGattCharacteristic ch,byte[] data,int status){ready(g,ch,status,data);}
            @Override public void onCharacteristicWrite(BluetoothGatt g,BluetoothGattCharacteristic ch,int status){acknowledged[0]=MOTOR_PULSE.equals(ch.getUuid())&&status==BluetoothGatt.GATT_SUCCESS;done.countDown();}
        };
        BluetoothGatt g=device.connectGatt(c,false,cb,BluetoothDevice.TRANSPORT_LE);if(g==null)throw new IOException("BLE");
        try{if(!done.await(5,TimeUnit.SECONDS)||!acknowledged[0])throw new IOException("Sin acuse");return obj("ok",true,"kind","motor","acknowledged",true,"durationMs",ms,"physicalMotionVerified",false);}
        finally{try{g.disconnect();}finally{g.close();}}
    }
    private JSONObject usb(String id)throws Exception{
        UsbManager manager=c.getSystemService(UsbManager.class);UsbDevice d=manager.getDeviceList().get(id);
        if(d==null||!manager.hasPermission(d))throw new IOException("Permiso USB de Android requerido");
        UsbDeviceConnection conn=manager.openDevice(d);if(conn==null)throw new IOException("USB");
        try{byte[] descriptor=conn.getRawDescriptors();JSONArray interfaces=new JSONArray();for(int i=0;i<d.getInterfaceCount();i++){UsbInterface f=d.getInterface(i);JSONArray ep=new JSONArray();for(int k=0;k<f.getEndpointCount();k++){UsbEndpoint e=f.getEndpoint(k);ep.put(obj("address",e.getAddress(),"direction",e.getDirection(),"type",e.getType(),"packet",e.getMaxPacketSize()));}interfaces.put(obj("class",f.getInterfaceClass(),"endpoints",ep));}
            return obj("ok",true,"vendor",d.getVendorId(),"product",d.getProductId(),"descriptorBytes",descriptor==null?0:descriptor.length,"interfaces",interfaces);
        }finally{conn.close();}
    }
    private JSONObject ble(String id,long ticket,String service,String characteristic)throws Exception{
        if(!bluetoothAllowed()||!BluetoothAdapter.checkBluetoothAddress(id))throw new IOException("Bluetooth");
        BluetoothManager manager=c.getSystemService(BluetoothManager.class);BluetoothAdapter a=manager.getAdapter();BluetoothDevice selected=null;
        for(BluetoothDevice d:a.getBondedDevices())if(id.equalsIgnoreCase(d.getAddress())){selected=d;break;}
        if(selected==null)throw new IOException("Dispositivo no emparejado");
        // Only inspect GATT services on an already paired device; no characteristic writes.
        CountDownLatch done=new CountDownLatch(1);JSONArray services=new JSONArray();boolean[] success={false};final byte[][] value={null};
        final UUID serviceId=service.isEmpty()?null:UUID.fromString(service),characteristicId=characteristic.isEmpty()?null:UUID.fromString(characteristic);if((serviceId==null)!=(characteristicId==null))throw new IOException("UUID");
        BluetoothGattCallback cb=new BluetoothGattCallback(){
            @Override public void onConnectionStateChange(BluetoothGatt g,int status,int state){if(status==BluetoothGatt.GATT_SUCCESS&&state==BluetoothProfile.STATE_CONNECTED&&ticket==generation&&active){try{if(!g.discoverServices())done.countDown();}catch(Exception e){done.countDown();}}else done.countDown();}
            @Override public void onServicesDiscovered(BluetoothGatt g,int status){
                if(status==BluetoothGatt.GATT_SUCCESS&&ticket==generation&&active){
                    for(BluetoothGattService s:g.getServices()){JSONArray cs=new JSONArray();for(BluetoothGattCharacteristic ch:s.getCharacteristics())cs.put(obj("uuid",ch.getUuid().toString(),"properties",ch.getProperties()));services.put(obj("uuid",s.getUuid().toString(),"characteristics",cs));}
                    if(serviceId!=null){try{BluetoothGattService s=g.getService(serviceId);BluetoothGattCharacteristic ch=s==null?null:s.getCharacteristic(characteristicId);if(ch!=null&&(ch.getProperties()&BluetoothGattCharacteristic.PROPERTY_READ)!=0&&g.readCharacteristic(ch))return;}catch(Exception ignored){}}
                    else success[0]=true;
                }done.countDown();
            }
            private void received(int status,byte[] bytes){if(status==BluetoothGatt.GATT_SUCCESS&&ticket==generation&&active&&bytes!=null&&bytes.length<=512){value[0]=bytes.clone();success[0]=true;}done.countDown();}
            @Override public void onCharacteristicRead(BluetoothGatt g,BluetoothGattCharacteristic ch,int status){received(status,ch.getValue());}
            @Override public void onCharacteristicRead(BluetoothGatt g,BluetoothGattCharacteristic ch,byte[] bytes,int status){received(status,bytes);}
        };
        BluetoothGatt g=selected.connectGatt(c,false,cb,BluetoothDevice.TRANSPORT_LE);if(g==null)throw new IOException("BLE");
        try{if(!done.await(8,TimeUnit.SECONDS)||!success[0])throw new IOException("BLE timeout");return obj("ok",true,"services",services,"valueBase64",value[0]==null?JSONObject.NULL:android.util.Base64.encodeToString(value[0],android.util.Base64.NO_WRAP));}
        finally{try{g.disconnect();}finally{g.close();}}
    }
    private static URI validateEndpoint(String endpoint)throws Exception{URI uri=new URI(endpoint);if(!"https".equals(uri.getScheme())||uri.getHost()==null||uri.getUserInfo()!=null||uri.getFragment()!=null||uri.getRawQuery()!=null||!"/status".equals(uri.getPath()))throw new IOException("URL");return uri;}
    private JSONObject wifi(String id)throws Exception{
        // Fixed owner-local endpoint, read-only HTTPS. No discovery scans, arbitrary ports or traffic to strangers.
        String endpoint=prefs.getString("httpsEndpoint","");if(endpoint.isEmpty()||!endpoint.equals(id))throw new IOException("Endpoint no autorizado");
        URI uri=validateEndpoint(endpoint);
        javax.net.ssl.HttpsURLConnection connection=(javax.net.ssl.HttpsURLConnection)uri.toURL().openConnection();connection.setInstanceFollowRedirects(false);connection.setConnectTimeout(3000);connection.setReadTimeout(3000);
        try{if(connection.getResponseCode()!=200)throw new IOException("HTTPS");return obj("ok",true,"status",new JSONObject(new String(ReleaseStore.read(connection.getInputStream(),16384),java.nio.charset.StandardCharsets.UTF_8)));}
        finally{connection.disconnect();}
    }
}
