package com.archmoba.robotruntime;
import android.content.Context;
import android.os.SystemClock;
import org.json.*;
import org.mozilla.javascript.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;

/** Isolated headless JS decision module. Only JSON crosses the native boundary. */
final class HeadlessBrain {
    interface Listener{void result(JSONObject output);}
    private final Context context;
    private final ExecutorService executor=Executors.newSingleThreadExecutor(),network=Executors.newSingleThreadExecutor();
    private final Factory factory=new Factory();
    private volatile String source="",status="Motor preparado";private volatile long revision=0;
    private boolean busy=false,initialized=false;private long lastRefresh=0;private int failures=0;private SignedModules.Package running;
    private Script compiled;private volatile SignedModules.Package incoming;private volatile boolean refreshing=false;
    HeadlessBrain(Context c){context=c;try{source=new String(ReleaseStore.read(c.getAssets().open("headless.js"),65536),StandardCharsets.UTF_8);}catch(Exception e){status="Módulo inicial no disponible";}}
    private static final class Factory extends ContextFactory{
        private long deadline;private int steps;
        private static final class BudgetExceeded extends Error{BudgetExceeded(){super("Presupuesto agotado");}}
        @Override protected org.mozilla.javascript.Context makeContext(){org.mozilla.javascript.Context cx=super.makeContext();cx.setOptimizationLevel(-1);cx.setInstructionObserverThreshold(1000);cx.setClassShutter(name->false);cx.setMaximumInterpreterStackDepth(100);deadline=System.nanoTime()+150000000L;steps=0;return cx;}
        @Override protected void observeInstructionCount(org.mozilla.javascript.Context cx,int count){steps+=count;if(steps>100000||System.nanoTime()>deadline)throw new BudgetExceeded();}
    }
    private Script compile(String script){return factory.call(cx->cx.compileString(script+"\n;JSON.stringify(step(JSON.parse(inputJson)));","futureo",1,null));}
    private String evaluate(Script script,String input){
        return factory.call(cx->{
            Scriptable scope=cx.initSafeStandardObjects(null,false);
            for(String name:new String[]{"Packages","java","javax","org","com","edu","net","getClass","JavaAdapter","JavaImporter"})scope.delete(name);
            ScriptableObject.putProperty(scope,"inputJson",input);
            Object result=script.exec(cx,scope);
            String out=org.mozilla.javascript.Context.toString(result);if(out.length()>65536)throw new EvaluatorException("Salida fuera de límites");return out;
        });
    }
    private void activate(SignedModules channel,SignedModules.Package p)throws Exception{
        String candidate=new String(p.data,StandardCharsets.UTF_8);
        Script trial=compile(candidate);JSONObject tested=new JSONObject(evaluate(trial,"{\"event\":\"selftest\"}"));
        if(tested.optJSONArray("actions")==null)throw new EvaluatorException("Contrato de módulo");
        channel.confirm("headless","js",65536,p);source=candidate;compiled=trial;revision=p.revision;running=p;failures=0;status="Módulo firmado r"+revision;
    }
    private void recover(){
        try{
            SignedModules channel=new SignedModules(context);if(running!=null)channel.reject("headless","js",65536,running);
            try{activate(channel,channel.cached("headless","js",65536));return;}catch(Exception ignored){}
        }catch(Exception ignored){}
        try{source=new String(ReleaseStore.read(context.getAssets().open("headless.js"),65536),StandardCharsets.UTF_8);compiled=compile(source);running=null;revision=0;failures=0;status="Recuperado módulo inicial";}catch(Exception ignored){source="";status="Motor en pausa";}
    }
    synchronized void tick(JSONObject input,Listener listener){
        if(busy||source.isEmpty())return;busy=true;executor.execute(()->{
            try{
                if(!initialized){
                    initialized=true;compiled=compile(source);
                    try{SignedModules ch=new SignedModules(context);activate(ch,ch.cached("headless","js",65536));}catch(Exception ignored){}
                }
                SignedModules.Package p=incoming;if(p!=null){incoming=null;if(running==null||p.revision!=revision||!p.hash.equals(running.hash)){
                    SignedModules ch=new SignedModules(context);try{activate(ch,p);}catch(Exception|Factory.BudgetExceeded bad){ch.reject("headless","js",65536,p);}
                }}
                long now=SystemClock.elapsedRealtime();
                if(!refreshing&&(lastRefresh==0||now-lastRefresh>300000)){
                    lastRefresh=now;refreshing=true;
                    network.execute(()->{try{incoming=new SignedModules(context).refresh("headless","js",65536);}catch(Exception ignored){}finally{refreshing=false;}});
                }
                if(failures<3&&compiled!=null){
                    JSONObject out=new JSONObject(evaluate(compiled,input.toString()));
                    if(out.optJSONArray("actions")==null)throw new EvaluatorException("Contrato de módulo");
                    failures=0;listener.result(out);
                }
            }catch(Exception|Factory.BudgetExceeded e){failures++;status="Error de módulo "+failures+"/3";if(failures>=3)recover();}
            finally{synchronized(this){busy=false;}}
        });
    }
    JSONObject status(){JSONObject j=new JSONObject();try{j.put("revision",revision).put("status",status).put("engine","Rhino interpreted");}catch(Exception ignored){}return j;}
}
