package com.archmoba.robotruntime;
import android.app.*;
import android.content.*;
import android.hardware.*;
import android.hardware.usb.*;
import android.bluetooth.*;
import android.os.*;
import org.json.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Safe, generic device discovery/sensor bridge. No unapproved actuator writes. */
final class HardwareBroker implements SensorEventListener {
    private final Context context;private final SensorManager sensors;
    private final ConcurrentHashMap<String,JSONObject> readings=new ConcurrentHashMap<>();
    private volatile boolean enabled=true;private volatile boolean foreground=false;private final Handler main=new Handler(Looper.getMainLooper());
    HardwareBroker(Context c){context=c;sensors=(SensorManager)c.getSystemService(Context.SENSOR_SERVICE);}
    private static JSONObject obj(Object... a){JSONObject o=new JSONObject();try{for(int i=0;i<a.length;i+=2)o.put((String)a[i],a[i+1]);}catch(Exception e){}return o;}
    static JSONObject capabilities(){return obj("abi",2,"graphics","canvas2d/webgl if supported","audio","WebAudio","vision","WebRTC foreground","sensor","automatic read-only","usb","enumeration + owner permission + descriptors; no raw writes","bluetooth","bonded inventory and BLE GATT reads via body API","storage","authorized SAF and persistent state","network","signed HTTPS/LAN release packages","extensions",new JSONArray(Arrays.asList("body-profile","driver-contract","skill","perception","renderer","source-provider")));}
    JSONObject snapshot(){
        JSONArray bonded=new JSONArray();try{BluetoothManager manager=(BluetoothManager)context.getSystemService(Context.BLUETOOTH_SERVICE);BluetoothAdapter adapter=manager==null?null:manager.getAdapter();if(adapter!=null)for(BluetoothDevice device:adapter.getBondedDevices()){bonded.put(obj("name",String.valueOf(device.getName()),"type",device.getType(),"bonded",true));}}catch(SecurityException ignored){}
        return obj("sensorEnabled",enabled,"readings",new JSONObject(readings),"bluetooth",bonded);
    }
    void settings(Activity a){
        new AlertDialog.Builder(a).setTitle("Recursos nativos").setItems(new String[]{enabled?"Detener lectura de sensores":"Autorizar sensores de movimiento y ambiente","Abrir ajustes Bluetooth de Android","Autorizar inventario Bluetooth"},(d,i)->{
            if(i==0){enabled=!enabled;if(enabled)resume();else pause();}
            else if(i==1){try{a.startActivity(new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS));}catch(Exception e){}}
            else if(Build.VERSION.SDK_INT>=31)a.requestPermissions(new String[]{android.Manifest.permission.BLUETOOTH_CONNECT},72);
        }).show();
    }
    JSONObject request(String op,JSONObject arg,boolean visible){
        if("inventory".equals(op))return snapshot();
        if("sensor.read".equals(op)&&visible&&enabled)return obj("ok",true,"values",new JSONObject(readings));
        return obj("ok",false,"error","Operación no autorizada o adaptador no implementado");
    }
    void resume(){foreground=true;if(!enabled||sensors==null)return;main.post(()->{if(!enabled||!foreground)return;for(int type:new int[]{Sensor.TYPE_ACCELEROMETER,Sensor.TYPE_GYROSCOPE,Sensor.TYPE_LIGHT,Sensor.TYPE_PROXIMITY,Sensor.TYPE_MAGNETIC_FIELD}){Sensor s=sensors.getDefaultSensor(type);if(s!=null)sensors.registerListener(this,s,SensorManager.SENSOR_DELAY_NORMAL);}});}
    void pause(){foreground=false;if(sensors!=null)sensors.unregisterListener(this);readings.clear();}
    void close(){enabled=false;pause();}
    @Override public void onSensorChanged(SensorEvent event){JSONArray a=new JSONArray();for(float x:event.values)try{a.put(Double.isFinite(x)?(double)x:0d);}catch(Exception e){}readings.put(event.sensor.getStringType(),obj("values",a,"timestamp",event.timestamp));}
    @Override public void onAccuracyChanged(Sensor sensor,int accuracy){}
}
