package com.archmoba.robotruntime;
import android.content.Context;
import ai.onnxruntime.*;
import org.json.*;
import java.nio.*;
import java.util.*;
import java.util.concurrent.*;

/** CPU inference for verified ONNX models with fixed, bounded float tensor inputs. */
final class NeuralEngine{
    private final Context c;private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private volatile JSONObject last=new JSONObject();private boolean busy=false;private long lastRun=0;private volatile long generation=0;
    private final Map<String,Long> lastChecks=new HashMap<>();
    synchronized void clear(){generation++;last=new JSONObject();}
    NeuralEngine(Context c){this.c=c;}
    private SignedModules.Package model(SignedModules channel,String id)throws Exception{long now=android.os.SystemClock.elapsedRealtime();Long last=lastChecks.get(id);if(last!=null&&now-last<300000){try{return channel.cached(id,"onnx",32*1024*1024);}catch(Exception ignored){}}lastChecks.put(id,now);if(lastChecks.size()>32)lastChecks.clear();return channel.refresh(id,"onnx",32*1024*1024);}
    synchronized JSONObject request(JSONObject a){
        if(busy||android.os.SystemClock.elapsedRealtime()-lastRun<2000)return json("ok",false,"error","Motor ocupado");
        String id=a.optString("id","");String source=a.optString("source","features");
        if(!id.matches("[a-z][a-z0-9_-]{0,30}"))return json("ok",false,"error","Modelo inválido");
        long[] shape;float[] data;
        try{
            JSONArray dims=a.getJSONArray("shape");if(dims.length()<1||dims.length()>4)throw new Exception();shape=new long[dims.length()];long size=1;for(int i=0;i<shape.length;i++){shape[i]=dims.getLong(i);if(shape[i]<1||shape[i]>16384||(size*=shape[i])>262144)throw new Exception();}
            if("rgb".equals(source))data=SignalBuffers.visual();else if("audio".equals(source))data=SignalBuffers.sound();else if("spectrum".equals(source))data=SignalBuffers.spectrum();
            else if("features".equals(source)){JSONArray x=a.getJSONArray("features");if(x.length()!=size||size>4096)throw new Exception();data=new float[x.length()];for(int i=0;i<data.length;i++){data[i]=(float)x.getDouble(i);if(!Float.isFinite(data[i]))throw new Exception();}}
            else throw new Exception();if(data==null||data.length!=size)throw new Exception();
        }catch(Exception e){return json("ok",false,"error","Fuente o dimensiones incompatibles");}
        busy=true;final long ticket=generation;lastRun=android.os.SystemClock.elapsedRealtime();last=json("ok",true,"pending",true,"id",id);
        worker.execute(()->{
            SignedModules channel=null;SignedModules.Package model=null;
            try{
                channel=new SignedModules(c);model=model(channel,id);
                if(ticket!=generation)return;
                OrtEnvironment env=OrtEnvironment.getEnvironment();
                try(OrtSession.SessionOptions opts=new OrtSession.SessionOptions()){
                    opts.setIntraOpNumThreads(1);opts.setInterOpNumThreads(1);
                    try(OrtSession session=env.createSession(model.data,opts);OnnxTensor tensor=OnnxTensor.createTensor(env,FloatBuffer.wrap(data),shape)){
                        if(session.getInputNames().size()!=1)throw new IllegalArgumentException("Se requiere una entrada");
                        try(OrtSession.Result r=session.run(Collections.singletonMap(session.getInputNames().iterator().next(),tensor))){
                            JSONArray outputs=new JSONArray();for(Map.Entry<String,OnnxValue> entry:r){OnnxValue v=entry.getValue();if(!(v instanceof OnnxTensor))continue;FloatBuffer buffer=((OnnxTensor)v).getFloatBuffer();if(buffer.remaining()>8192)throw new IllegalArgumentException("Salida demasiado grande");JSONArray values=new JSONArray();while(buffer.hasRemaining()){float x=buffer.get();values.put(Float.isFinite(x)?(double)x:0d);}outputs.put(json("name",entry.getKey(),"values",values));}
                            if(ticket==generation){channel.confirm(id,"onnx",32*1024*1024,model);last=json("ok",true,"pending",false,"id",id,"revision",model.revision,"outputs",outputs);}
                        }
                    }
                }
            }catch(Exception|LinkageError e){if(channel!=null&&model!=null){try{channel.cached(id,"onnx",32*1024*1024);}catch(Exception ignored){}}if(ticket==generation)last=json("ok",false,"pending",false,"id",id,"error","Modelo no disponible o incompatible");}
            finally{Arrays.fill(data,0f);synchronized(this){busy=false;}}
        });return last;
    }
    JSONObject result(){return last;}
    private static JSONObject json(Object... kv){JSONObject j=new JSONObject();try{for(int i=0;i<kv.length;i+=2)j.put((String)kv[i],kv[i+1]);}catch(Exception ignored){}return j;}
}
