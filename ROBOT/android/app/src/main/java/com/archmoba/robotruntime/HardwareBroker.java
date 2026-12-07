package com.archmoba.robotruntime;
import android.app.Activity;
import android.content.Context;
import android.bluetooth.*;
import org.json.*;
import java.util.*;
/** Backward-compatible bridge delegates to the single native sensor owner. */
final class HardwareBroker {
    private final Context context;
    private volatile boolean foreground;
    HardwareBroker(Context c){context=c.getApplicationContext();}
    private static JSONObject obj(Object... a){JSONObject o=new JSONObject();try{for(int i=0;i<a.length;i+=2)o.put((String)a[i],a[i+1]);}catch(Exception e){}return o;}
    static JSONObject capabilities(){return obj("abi",2,"graphics","canvas2d/webgl if supported","audio","WebAudio and local spectral processing","vision","WebRTC foreground, native authorized floating vision","sensor","single automatic read-only sensor owner","usb","owner permission + descriptors; no raw writes","bluetooth","bonded devices and BLE through body API","storage","authorized SAF and SQLite","network","signed packages and approved HTTPS peripheral","extensions",new JSONArray(Arrays.asList("body-profile","driver-contract","skill","perception","renderer","source-provider")));}
    JSONObject snapshot(){
        JSONObject state=BodyRuntime.get(context).sensorSnapshot();
        JSONArray bonded=new JSONArray();try{BluetoothManager manager=context.getSystemService(BluetoothManager.class);BluetoothAdapter adapter=manager==null?null:manager.getAdapter();if(adapter!=null)for(BluetoothDevice d:adapter.getBondedDevices())bonded.put(obj("name",String.valueOf(d.getName()),"type",d.getType(),"bonded",true));}catch(Exception ignored){}
        return obj("sensorEnabled",state.optBoolean("enabled"),"readings",state.optJSONObject("values"),"bluetooth",bonded);
    }
    JSONObject request(String op,JSONObject arg,boolean visible){if("inventory".equals(op))return snapshot();if("sensor.read".equals(op)&&visible&&foreground){JSONObject s=BodyRuntime.get(context).sensorSnapshot();return obj("ok",s.optBoolean("active"),"values",s.optJSONObject("values"));}return obj("ok",false,"error","Operación no autorizada");}
    void settings(Activity a){}
    void resume(){foreground=true;}
    void pause(){foreground=false;}
    void close(){pause();}
}
