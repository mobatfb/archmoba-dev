package com.archmoba.robotruntime;
import org.json.*;
import java.io.IOException;
import java.util.*;

/** Declarative, signed driver profile; no executable code or generic transfer. */
final class DeviceProfile {
    static final String PROTOCOL="FUTUREO-DEVICE/1";
    static final int LIMIT=16384;
    final int baud;final String name,probe,probeReply,replyPrefix,read,on,off;
    private DeviceProfile(int baud,String name,String probe,String probeReply,String replyPrefix,String read,String on,String off){
        this.baud=baud;this.name=name;this.probe=probe;this.probeReply=probeReply;this.replyPrefix=replyPrefix;this.read=read;this.on=on;this.off=off;
    }
    static String id(int vendor,int product){return String.format(Locale.ROOT,"usb-%04x-%04x",vendor,product);}
    private static String literal(JSONObject j,String key,boolean required)throws Exception{
        String s=j.optString(key,"");if((required&&s.isEmpty())||s.length()>128||s.indexOf('\n')>=0||s.indexOf('\r')>=0)throw new IOException("Invalid literal");return s;
    }
    static DeviceProfile parse(JSONObject j,int vendor,int product)throws Exception{return parse(j,vendor,product,"cdc-acm");}
    static DeviceProfile parse(JSONObject j,int vendor,int product,String transport)throws Exception{
        if(j.getInt("schema")!=1||j.getInt("vendor")!=vendor||j.getInt("product")!=product||!Arrays.asList("cdc-acm","ch34x","ftdi","cp210x").contains(transport)||!transport.equals(j.getString("transport")))throw new IOException("Incompatible profile");
        int baud=j.getInt("baud");if(!Arrays.asList(9600,19200,38400,57600,115200).contains(baud))throw new IOException("Invalid baud");
        return new DeviceProfile(baud,literal(j,"name",true),literal(j,"probe",true),literal(j,"probeReply",true),literal(j,"replyPrefix",true),literal(j,"read",false),literal(j,"indicatorOn",false),literal(j,"indicatorOff",false));
    }
    JSONObject describe()throws JSONException{
        JSONArray ops=new JSONArray();if(!read.isEmpty())ops.put("sensor.read");if(!on.isEmpty()&&!off.isEmpty())ops.put("indicator.set");
        return new JSONObject().put("protocol","signed-serial").put("name",name).put("operations",ops);
    }
    String command(String op,int value){
        if("sensor.read".equals(op)&&!read.isEmpty())return read;
        if("indicator.set".equals(op)&&!on.isEmpty()&&!off.isEmpty()&&(value==0||value==1))return value==1?on:off;
        return null;
    }
    static JSONObject describeSelf(JSONObject hello)throws JSONException{
        if(!PROTOCOL.equals(hello.optString("protocol"))||!"describe".equals(hello.optString("type")))throw new JSONException("Protocol");
        JSONArray offered=hello.optJSONArray("operations"),allowed=new JSONArray();
        if(offered!=null)for(String op:new String[]{"sensor.read","indicator.set"})for(int i=0;i<Math.min(32,offered.length());i++)if(op.equals(offered.optString(i))){allowed.put(op);break;}
        String name=hello.optString("name","Serial device");if(name.length()>80)name=name.substring(0,80);
        return new JSONObject().put("protocol",PROTOCOL).put("name",name).put("operations",allowed);
    }
    static boolean supports(JSONObject description,String op){
        JSONArray list=description==null?null:description.optJSONArray("operations");if(list==null)return false;
        for(int i=0;i<list.length();i++)if(op.equals(list.optString(i)))return true;return false;
    }
}
