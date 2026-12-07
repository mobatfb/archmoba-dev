package com.archmoba.robotruntime;
import android.content.Context;
import android.os.SystemClock;
import ai.onnxruntime.*;
import org.json.*;
import java.nio.*;
import java.util.*;
import java.util.concurrent.*;

/** One reusable local CPU session, bounded tensors, idle eviction and cooperative cancellation.
 * Model weights and semantics are supplied only through the authenticated module channel.
 */
final class NeuralEngine {
    private static final int MODEL_MAX=32*1024*1024;
    private static final long IDLE_MS=45000,REFRESH_MS=300000,RUN_MS=2500;
    private final Context c;
    private final ScheduledThreadPoolExecutor worker=new ScheduledThreadPoolExecutor(1),watchdog=new ScheduledThreadPoolExecutor(1);
    private final Object runLock=new Object();
    private OrtSession.RunOptions currentRun;
    private volatile JSONObject last=new JSONObject();
    private boolean busy=false;
    private long lastRun=0;
    private volatile long generation=0;
    // The session and metadata are used exclusively by the single inference worker.
    private OrtSession session;
    private String sessionId="",sessionHash="";
    private long sessionRevision=0;
    private boolean confirmed=false;
    private SignedModules.Package pending;
    private ScheduledFuture<?> idle;
    private final LinkedHashMap<String,Long> nextCheck=new LinkedHashMap<String,Long>(16,.75f,true){
        @Override protected boolean removeEldestEntry(Map.Entry<String,Long> entry){return size()>16;}
    };
    NeuralEngine(Context c){this.c=c.getApplicationContext();worker.setRemoveOnCancelPolicy(true);watchdog.setRemoveOnCancelPolicy(true);}
    synchronized void clear(){
        generation++;last=new JSONObject();
        final long ticket=generation;watchdog.execute(()->{synchronized(runLock){if(ticket==generation&&currentRun!=null)try{currentRun.setTerminate(true);}catch(Exception ignored){}}});
        worker.execute(this::dropSession);
    }
    private void dropSession(){
        if(idle!=null){idle.cancel(false);idle=null;}
        if(session!=null){try{session.close();}catch(Exception ignored){}session=null;}
        sessionId="";sessionHash="";sessionRevision=0;confirmed=false;pending=null;
    }
    private void keepWarm(){
        if(idle!=null)idle.cancel(false);
        idle=worker.schedule(this::dropSession,IDLE_MS,TimeUnit.MILLISECONDS);
    }
    private void open(String id,SignedModules.Package model,boolean active)throws Exception{
        dropSession();
        OrtEnvironment env=OrtEnvironment.getEnvironment();
        try(OrtSession.SessionOptions options=new OrtSession.SessionOptions()){
            options.setIntraOpNumThreads(1);options.setInterOpNumThreads(1);
            options.setMemoryPatternOptimization(false);
            session=env.createSession(model.data,options);
        }
        try{
            if(session.getInputNames().size()!=1||session.getOutputNames().isEmpty()||session.getOutputNames().size()>8)throw new IllegalArgumentException("Contrato ONNX");
            ValueInfo info=session.getInputInfo().values().iterator().next().getInfo();
            if(!(info instanceof TensorInfo)||((TensorInfo)info).type!=OnnxJavaType.FLOAT)throw new IllegalArgumentException("Entrada float requerida");
            for(NodeInfo node:session.getOutputInfo().values()){
                if(!(node.getInfo() instanceof TensorInfo))throw new IllegalArgumentException("Salida no tensor");
                long count=((TensorInfo)node.getInfo()).getNumElements();
                if(count>TensorContract.MAX_OUTPUT)throw new IllegalArgumentException("Salida grande");
            }
            sessionId=id;sessionHash=model.hash;sessionRevision=model.revision;confirmed=active;
            pending=active?null:model;
        }catch(Exception e){dropSession();throw e;}
    }
    private void prepare(SignedModules channel,String id)throws Exception{
        long now=SystemClock.elapsedRealtime(),due=nextCheck.getOrDefault(id,0L);
        if(session!=null&&id.equals(sessionId)&&now<due)return;
        SignedModules.Package model=null;
        if(now>=due){
            nextCheck.put(id,now+REFRESH_MS);
            try{model=channel.refresh(id,"onnx",MODEL_MAX);}catch(Exception e){nextCheck.put(id,now+60000);}
        }
        if(model==null){
            if(session!=null&&id.equals(sessionId))return;
            model=channel.cached(id,"onnx",MODEL_MAX);
        }
        if(session!=null&&id.equals(sessionId)&&model.hash.equals(sessionHash))return;
        // Only one session at a time. The verified previous package remains on disk.
        try{open(id,model,channel.isActive(id,"onnx",model));}
        catch(OrtException|IllegalArgumentException malformed){
            channel.reject(id,"onnx",MODEL_MAX,model);
            SignedModules.Package previous=channel.cached(id,"onnx",MODEL_MAX);
            open(id,previous,true);
        }
    }
    synchronized JSONObject request(JSONObject a){
        long now=SystemClock.elapsedRealtime();
        if(busy||lastRun!=0&&now-lastRun<2000)return json("ok",false,"error","Motor ocupado");
        String id=a.optString("id",""),source=a.optString("source","features");
        if(!id.matches("[a-z][a-z0-9_-]{0,30}"))return json("ok",false,"error","Modelo inválido");
        long[] shape;float[] data;
        try{
            JSONArray dims=a.getJSONArray("shape");if(dims.length()<1||dims.length()>4)throw new Exception();
            shape=new long[dims.length()];for(int i=0;i<shape.length;i++)shape[i]=dims.getLong(i);
            int size=TensorContract.count(shape,TensorContract.MAX_INPUT);if(size<1)throw new Exception();
            if("rgb".equals(source)){
                boolean nhwc="nhwc".equals(a.optString("layout","nchw"));int[] wh=TensorContract.rgb(shape,nhwc);
                if(wh==null)throw new Exception();data=SignalBuffers.visual(wh[0],wh[1],nhwc);
            }else if("audio".equals(source))data=SignalBuffers.sound(size);
            else if("spectrum".equals(source))data=SignalBuffers.spectrum();
            else if("features".equals(source)){
                JSONArray x=a.getJSONArray("features");if(x.length()!=size||size>TensorContract.MAX_FEATURES)throw new Exception();
                data=new float[size];for(int i=0;i<size;i++){data[i]=(float)x.getDouble(i);if(!Float.isFinite(data[i]))throw new Exception();}
            }else throw new Exception();
            if(data==null||data.length!=size)throw new Exception();
        }catch(Exception e){return json("ok",false,"error","Fuente o dimensiones incompatibles");}
        busy=true;final long ticket=generation;lastRun=now;last=json("ok",true,"pending",true,"id",id);
        worker.execute(()->{
            try{
                if(ticket!=generation||CompanionEnergy.low(c))return;
                SignedModules channel=new SignedModules(c);prepare(channel,id);
                if(ticket!=generation||CompanionEnergy.low(c))return;
                TensorInfo info=(TensorInfo)session.getInputInfo().values().iterator().next().getInfo();
                if(!TensorContract.matches(info.getShape(),shape))throw new IllegalArgumentException("Dimensiones del modelo");
                JSONArray outputs=run(data,shape,ticket);
                if(ticket==generation){
                    if(!confirmed&&pending!=null){channel.confirm(id,"onnx",MODEL_MAX,pending);confirmed=true;pending=null;}
                    last=json("ok",true,"pending",false,"id",id,"revision",sessionRevision,"outputs",outputs);
                }
            }catch(Exception|LinkageError e){
                if(ticket==generation)last=json("ok",false,"pending",false,"id",id,"error","Modelo, datos o presupuesto incompatibles");
                if(!confirmed||e instanceof OrtException||e instanceof LinkageError)dropSession();
            }finally{
                Arrays.fill(data,0f);if(ticket==generation&&session!=null)keepWarm();else if(ticket!=generation)dropSession();
                synchronized(this){busy=false;if(ticket==generation&&last.optBoolean("pending",false))last=json("ok",false,"pending",false,"id",id,"error","Inferencia suspendida");}
            }
        });return last;
    }
    private JSONArray run(float[] data,long[] shape,long ticket)throws Exception{
        OrtEnvironment env=OrtEnvironment.getEnvironment();
        FloatBuffer direct=ByteBuffer.allocateDirect(data.length*4).order(ByteOrder.nativeOrder()).asFloatBuffer();direct.put(data).rewind();
        try(OnnxTensor tensor=OnnxTensor.createTensor(env,direct,shape);OrtSession.RunOptions options=new OrtSession.RunOptions()){
            synchronized(runLock){if(ticket!=generation)throw new CancellationException();currentRun=options;}
            ScheduledFuture<?> timer=watchdog.schedule(()->{synchronized(runLock){if(currentRun==options)try{options.setTerminate(true);}catch(Exception ignored){}}},RUN_MS,TimeUnit.MILLISECONDS);
            try(OrtSession.Result r=session.run(Collections.singletonMap(session.getInputNames().iterator().next(),tensor),options)){
                JSONArray outputs=new JSONArray();int total=0;
                for(Map.Entry<String,OnnxValue> entry:r){
                    if(!(entry.getValue() instanceof OnnxTensor))throw new IllegalArgumentException("Salida no tensor");
                    OnnxTensor value=(OnnxTensor)entry.getValue();TensorInfo info=value.getInfo();long size=info.getNumElements();
                    if(size<0||size>TensorContract.MAX_OUTPUT-total)throw new IllegalArgumentException("Salida demasiado grande");
                    total+=(int)size;JSONArray values=new JSONArray();
                    FloatBuffer floats=info.type==OnnxJavaType.FLOAT?value.getFloatBuffer():null;
                    if(floats!=null){while(floats.hasRemaining()){float x=floats.get();values.put(Float.isFinite(x)?(double)x:0d);}}
                    else if(info.type==OnnxJavaType.INT64){LongBuffer longs=value.getLongBuffer();while(longs.hasRemaining())values.put(longs.get());}
                    else if(info.type==OnnxJavaType.INT32){IntBuffer ints=value.getIntBuffer();while(ints.hasRemaining())values.put(ints.get());}
                    else throw new IllegalArgumentException("Tipo de salida no compatible");
                    JSONArray dimensions=new JSONArray();for(long d:info.getShape())dimensions.put(d);
                    outputs.put(json("name",entry.getKey(),"shape",dimensions,"values",values));
                }
                return outputs;
            }finally{timer.cancel(false);synchronized(runLock){currentRun=null;}direct.clear();while(direct.hasRemaining())direct.put(0f);}
        }
    }
    JSONObject result(){return last;}
    private static JSONObject json(Object... kv){JSONObject j=new JSONObject();try{for(int i=0;i<kv.length;i+=2)j.put((String)kv[i],kv[i+1]);}catch(Exception ignored){}return j;}
}
