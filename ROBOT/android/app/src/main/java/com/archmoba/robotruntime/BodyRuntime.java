package com.archmoba.robotruntime;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.hardware.*;
import android.hardware.camera2.*;
import android.location.*;
import android.media.AudioManager;
import android.os.*;
import android.speech.tts.*;
import android.util.AtomicFile;
import android.widget.Toast;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.HttpsURLConnection;

/** Stable Android body: constrained commands, autonomous data-driven events and owner grants. */
final class BodyRuntime implements SensorEventListener {
    private static final String URL="https://raw.githubusercontent.com/mobatfb/archmoba-dev/main/ROBOT/body/program.properties";
    private static final String CHANNEL="robot-body-events";
    private static volatile BodyRuntime instance;
    static BodyRuntime get(Context c){BodyRuntime r=instance;if(r==null)synchronized(BodyRuntime.class){if(instance==null)instance=new BodyRuntime(c.getApplicationContext());r=instance;}return r;}
    static BodyProgram program(){BodyRuntime r=instance;return r==null?null:r.program;}
    static boolean curious(){BodyRuntime r=instance;return r!=null&&SystemClock.elapsedRealtime()<r.curiousUntil;}
    static void event(String type,double value){BodyRuntime r=instance;if(r!=null)r.onEvent(type,value);}
    private final Context c;
    private final SharedPreferences prefs;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService fetch=Executors.newSingleThreadExecutor();
    private final ThreadPoolExecutor storage=new ThreadPoolExecutor(1,1,0L,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(64),new ThreadPoolExecutor.AbortPolicy());
    private final SensorManager sensors;private final BodyJournal journal;
    private final HeadlessBrain headless;private final NeuralEngine neural;
    private final PeripheralHub peripheral;private final DeviceDiscovery devices;private final PositionEngine position;private final TaskQueue tasks;private final ResourceGuard resources;
    private volatile long lifeGeneration=0;private boolean wasActive=false,wasHeavy=false;
    private long lastActivity=0,lastPositionRequest=0;private int fetchFailures=0;private volatile boolean storageBusy=false;private String savedState="";
    private volatile JSONObject headlessState=new JSONObject();private long lastStateSave=0;private boolean stateLoaded=false;private long memoryGeneration=0;
    private final Map<String,Double> lastEvents=new ConcurrentHashMap<>();
    private final File cache;
    private final Map<String,JSONObject> readings=new ConcurrentHashMap<>();
    private final Map<String,Long> cooldowns=new HashMap<>(),sensorTimes=new HashMap<>();
    private volatile BodyProgram program;private volatile String update="Programa local";
    private volatile boolean foreground=false,overlay=false,registered=false;
    private volatile long curiousUntil=0;
    private volatile long ticks=0,actions=0;
    private long lastFetch=0,ruleRevision=-1,lastVibrate=0,lastNotify=0,lastSpeak=0,lastTorch=0;
    private boolean fetching=false,ticking=false;
    private final Runnable clock=new Runnable(){@Override public void run(){if(!foreground&&!overlay){ticking=false;return;}try{tick();}catch(RuntimeException e){update="Ciclo recuperado";}finally{if(foreground||overlay)main.postDelayed(this,RuntimeBudget.interval(wasActive,wasHeavy,foreground,RuntimeBudget.recent(SystemClock.elapsedRealtime(),lastActivity,15000),tasks.count()>0));else ticking=false;}}};
    private void ensureClock(){if(!ticking&&(foreground||overlay)){ticking=true;main.post(clock);}}
    private TextToSpeech tts;private int speechGeneration=0;
    private CameraManager torchManager;private String torchId;
    private BodyRuntime(Context context){
        c=context;prefs=c.getSharedPreferences("body-capabilities",Context.MODE_PRIVATE);
        cache=new File(c.getFilesDir(),"body-program.properties");sensors=c.getSystemService(SensorManager.class);journal=new BodyJournal(c);headless=new HeadlessBrain(c);neural=new NeuralEngine(c);peripheral=new PeripheralHub(c);devices=new DeviceDiscovery(c);position=new PositionEngine(c);tasks=new TaskQueue(c);resources=new ResourceGuard(c);
        storage.execute(()->{JSONObject initial=new JSONObject();try{initial=new JSONObject(PersonalStore.get(c).knowledge("runtime.headless.state"));}catch(Exception ignored){}final JSONObject restored=initial;main.post(()->{headlessState=restored;savedState=restored.toString();stateLoaded=true;});});
        try{program=BodyProgram.parse(ReleaseStore.read(c.getAssets().open("program.properties"),BodyProgram.MAX_BYTES));}catch(Exception e){update="Programa base inválido";}
        try{program=BodyProgram.accept(program,BodyProgram.parse(ReleaseStore.read(new AtomicFile(cache).openRead(),BodyProgram.MAX_BYTES)));update="Programa guardado";}catch(Exception ignored){}
    }
    private static JSONObject obj(Object... args){JSONObject j=new JSONObject();try{for(int i=0;i<args.length;i+=2)j.put((String)args[i],args[i+1]);}catch(Exception ignored){}return j;}
    boolean allowed(String capability){return BodyDefaults.enabled(capability,prefs.contains(capability)?prefs.getBoolean(capability,false):null);}
    String[] initialPermissions(Activity a){
        ArrayList<String> out=new ArrayList<>();
        if(allowed("location")&&!prefs.getBoolean("askedLocationV2",false)&&a.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED){
            // Do not re-prompt an explicit previous coarse-location refusal.
            boolean deniedBefore=prefs.getBoolean("askedLocation",false)&&a.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)!=PackageManager.PERMISSION_GRANTED;
            if(!deniedBefore){out.add(Manifest.permission.ACCESS_COARSE_LOCATION);out.add(Manifest.permission.ACCESS_FINE_LOCATION);}
        }
        if(Build.VERSION.SDK_INT>=31&&!prefs.getBoolean("askedBluetooth",false)&&a.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED)out.add(Manifest.permission.BLUETOOTH_CONNECT);
        if(allowed("notifications")&&Build.VERSION.SDK_INT>=33&&!prefs.getBoolean("askedNotifications",false)&&a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)out.add(Manifest.permission.POST_NOTIFICATIONS);
        return out.toArray(new String[0]);
    }
    void markPermissionsAsked(String[] requested){
        SharedPreferences.Editor ed=prefs.edit();
        for(String permission:requested){
            if(Manifest.permission.ACCESS_COARSE_LOCATION.equals(permission)||Manifest.permission.ACCESS_FINE_LOCATION.equals(permission))ed.putBoolean("askedLocation",true).putBoolean("askedLocationV2",true);
            if(Manifest.permission.BLUETOOTH_CONNECT.equals(permission))ed.putBoolean("askedBluetooth",true);
            if(Manifest.permission.POST_NOTIFICATIONS.equals(permission))ed.putBoolean("askedNotifications",true);
        }
        ed.apply();
    }
    private boolean unlocked(){PowerManager p=c.getSystemService(PowerManager.class);KeyguardManager k=c.getSystemService(KeyguardManager.class);return p!=null&&p.isInteractive()&&(k==null||!k.isKeyguardLocked());}
    private boolean active(){return (foreground||overlay)&&unlocked()&&!CompanionEnergy.low(c)&&!BrainFaceState.voiceBlocked(BrainFaceState.read(c.getSharedPreferences("launcher-face",Context.MODE_PRIVATE)));}
    private boolean inCall(){AudioManager a=c.getSystemService(AudioManager.class);return a!=null&&a.getMode()!=AudioManager.MODE_NORMAL;}
    void foreground(boolean value){if(foreground==value)return;foreground=value;lifeGeneration++;if(!value){lastPositionRequest=0;stopSpeech();torchOff();flushState(true);}sync();ensureClock();}
    void overlay(boolean value){if(overlay==value)return;overlay=value;lifeGeneration++;if(!value){curiousUntil=0;flushState(true);}sync();ensureClock();}
    void sync(){
        boolean alive=active(),heavy=alive&&resources.allowHeavy();boolean changed=alive!=wasActive||heavy!=wasHeavy;if(changed){lifeGeneration++;wasActive=alive;wasHeavy=heavy;}
        position.sync(alive&&foreground&&allowed("location")&&RuntimeBudget.recent(SystemClock.elapsedRealtime(),lastPositionRequest,60000));peripheral.active(heavy);devices.active(heavy);
        boolean want=alive&&allowed("sensors")&&sensors!=null;
        if(want&&!registered){
            registered=true;
            for(int type:new int[]{Sensor.TYPE_ACCELEROMETER,Sensor.TYPE_GYROSCOPE,Sensor.TYPE_LIGHT,Sensor.TYPE_PROXIMITY,Sensor.TYPE_MAGNETIC_FIELD,Sensor.TYPE_ROTATION_VECTOR,Sensor.TYPE_PRESSURE,Sensor.TYPE_GRAVITY,Sensor.TYPE_LINEAR_ACCELERATION,Sensor.TYPE_AMBIENT_TEMPERATURE,Sensor.TYPE_RELATIVE_HUMIDITY}){
                try{Sensor sensor=sensors.getDefaultSensor(type);if(sensor!=null)sensors.registerListener(this,sensor,SensorManager.SENSOR_DELAY_NORMAL,400000);}catch(RuntimeException ignored){}
            }
        }else if(!want&&registered){sensors.unregisterListener(this);registered=false;readings.clear();sensorTimes.clear();}
        if(changed&&!heavy)neural.clear();
        if(!alive){curiousUntil=0;if(changed){stopSpeech();torchOff();SignalBuffers.clearImage();SignalBuffers.clearAudio();lastEvents.clear();flushState(true);}}
        if(tts!=null&&(inCall()||!allowed("speech")))stopSpeech();
    }
    void tick(){
        sync();if(!active())return;ticks++;
        onEvent("system.tick",ticks);int battery=CompanionEnergy.percent(c);if(battery>=0)onEvent("system.battery",battery);
        refresh(false);
        if(tasks.count()>0&&!storageBusy){storageBusy=true;final long ticket=lifeGeneration;
            try{storage.execute(()->{JSONArray due;try{due=tasks.due();}catch(RuntimeException e){due=new JSONArray();}final JSONArray ready=due;main.post(()->{storageBusy=false;if(ticket!=lifeGeneration||!active())return;for(int i=0;i<ready.length();i++){JSONObject task=ready.optJSONObject(i);if(task!=null&&action(task.optString("action"),task.optString("arg"))){actions++;record("scheduled",task.optString("action"));}}});});}catch(RejectedExecutionException e){storageBusy=false;}
        }
        flushState(false);
        if(resources.allowHeavy()){devices.scan();tickBrain();}
    }
    private void tickBrain(){
        if(!active()||!stateLoaded)return;
        final long ticket=lifeGeneration;
        final JSONObject input=obj("resources",resources.status(),"peripheral",peripheral.result(),"devices",devices.status(),"tasks",tasks.count(),"location",foreground?position.snapshot():obj("ok",false),"event","tick","time",System.currentTimeMillis(),"state",headlessState,"signals",SignalBuffers.status(),"sensors",sensorSnapshot(),"events",new JSONObject(lastEvents),"vision",FloatingVisionService.snapshot(),"voice",FloatingFaceService.voiceSnapshot(),"inference",neural.result());
        headless.tick(input,output->main.post(()->{if(ticket==lifeGeneration)applyBrain(output);}));
    }
    private void applyBrain(JSONObject output){
        if(!active()||!resources.allowHeavy())return;
        JSONObject next=output.optJSONObject("state");if(next!=null&&next.toString().length()<=32768){headlessState=next;flushState(false);}
        JSONArray list=output.optJSONArray("actions");if(list==null)return;
        for(int i=0;i<Math.min(4,list.length());i++){JSONObject cmd=list.optJSONObject(i);if(cmd==null)continue;String op=cmd.optString("action",""),arg=cmd.optString("arg","");
            if("infer".equals(op)){if(resources.allowHeavy())neural.request(cmd);continue;}
            if("peripheral".equals(op)){if(resources.allowHeavy())peripheral.request(cmd);continue;}
            if("device".equals(op)){if(resources.allowHeavy())devices.execute(cmd);continue;}
            if("schedule".equals(op)){schedule(cmd);continue;}
            if("locate".equals(op)){if(foreground)requestPosition();continue;}
            if("motor".equals(op)){if(resources.allowHeavy())peripheral.motor(cmd);continue;}
            if(BodyProgram.ACTIONS.contains(op)&&arg.length()<=240&&action(op,arg)){actions++;record("headless",op);}
        }
    }
    private boolean stateWriting=false;
    private void flushState(boolean force){
        if(!stateLoaded)return;String raw=headlessState.toString();long now=SystemClock.elapsedRealtime();if(stateWriting||raw.equals(savedState)||(!force&&lastStateSave!=0&&now-lastStateSave<30000)||storage.getQueue().remainingCapacity()==0)return;
        stateWriting=true;final long ticket=memoryGeneration;try{storage.execute(()->{boolean success=false;try{PersonalStore.get(c).knowledge("runtime.headless.state",raw);success=true;}catch(Exception ignored){}final boolean ok=success;main.post(()->{stateWriting=false;lastStateSave=SystemClock.elapsedRealtime();if(ok&&ticket==memoryGeneration)savedState=raw;});});}catch(RejectedExecutionException e){stateWriting=false;}
    }
    void refresh(boolean force){
        if(!active()||!resources.allowHeavy())return;
        long now=SystemClock.elapsedRealtime();
        if(fetching||lastFetch!=0&&now-lastFetch<(force?10000:Math.max(300000,RuntimeBudget.failureDelay(fetchFailures))))return;
        fetching=true;lastFetch=now;update="Consultando programa";
        fetch.execute(()->{
            BodyProgram result=null;String message;
            try{
                HttpsURLConnection conn=(HttpsURLConnection)new URL(URL).openConnection();conn.setConnectTimeout(5000);conn.setReadTimeout(7000);conn.setInstanceFollowRedirects(false);conn.setRequestProperty("Accept-Encoding","identity");
                byte[] raw;try{if(conn.getResponseCode()!=200||conn.getContentLengthLong()>BodyProgram.MAX_BYTES)throw new IOException("Canal no disponible");raw=ReleaseStore.read(conn.getInputStream(),BodyProgram.MAX_BYTES);}finally{conn.disconnect();}
                result=BodyProgram.accept(program,BodyProgram.parse(raw));if(program==null||!result.content.equals(program.content))ReleaseStore.write(cache,raw);
                message="Programa GitHub r"+result.revision;
            }catch(Exception e){message="Sin actualización válida · conservando programa local";}
            final BodyProgram next=result;final String status=message;
            main.post(()->{if(next!=null){program=next;fetchFailures=0;}else fetchFailures=Math.min(6,fetchFailures+1);update=status;fetching=false;});
        });
    }
    @Override public void onSensorChanged(SensorEvent e){
        if(!registered||!active()||!allowed("sensors"))return;
        String key=e.sensor.getStringType();long now=SystemClock.elapsedRealtime(),last=sensorTimes.getOrDefault(key,0L);if(now-last<400)return;sensorTimes.put(key,now);
        JSONArray a=new JSONArray();for(float v:e.values)try{a.put(Float.isFinite(v)?(double)v:0d);}catch(Exception ignored){}
        readings.put(key,obj("values",a,"timestamp",e.timestamp));
        int type=e.sensor.getType();if(e.values.length==0)return;
        if(type==Sensor.TYPE_LIGHT)onEvent("sensor.light",e.values[0]);
        else if(type==Sensor.TYPE_PROXIMITY)onEvent("sensor.proximity",e.values[0]);
        else if(type==Sensor.TYPE_PRESSURE)onEvent("sensor.pressure",e.values[0]);
        else if(e.values.length>=3&&(type==Sensor.TYPE_LINEAR_ACCELERATION||type==Sensor.TYPE_ACCELEROMETER||type==Sensor.TYPE_GYROSCOPE)){
            double x=e.values[0],y=e.values[1],z=e.values[2],m=Math.sqrt(x*x+y*y+z*z);
            if(type==Sensor.TYPE_ACCELEROMETER)m=Math.abs(m-9.81);
            onEvent(type==Sensor.TYPE_GYROSCOPE?"sensor.rotation":"sensor.motion",m);
        }
    }
    @Override public void onAccuracyChanged(Sensor s,int accuracy){}
    JSONObject sensorSnapshot(){return obj("enabled",allowed("sensors"),"active",registered,"values",new JSONObject(readings));}
    private void onEvent(String type,double value){
        if(Looper.myLooper()!=Looper.getMainLooper()){main.post(()->onEvent(type,value));return;}
        BodyProgram p=program;if(p==null||!active()||!BodyProgram.EVENTS.contains(type)||!Double.isFinite(value))return;
        lastEvents.put(type,value);if(("visual.motion".equals(type)&&value>.04)||("sound.level".equals(type)&&value>.13)||("sensor.motion".equals(type)&&value>1.5))lastActivity=SystemClock.elapsedRealtime();
        if(ruleRevision!=p.revision){cooldowns.clear();ruleRevision=p.revision;}
        long now=SystemClock.elapsedRealtime();
        for(BodyProgram.Rule r:p.rules){
            Long last=cooldowns.get(r.id);
            if(!r.match(type,value)||last!=null&&now-last<r.cooldown)continue;
            cooldowns.put(r.id,now); // failed commands are throttled too
            if(action(r.action,r.arg)){actions++;record(type,r.action);}
        }
    }
    private void record(String event,String action){if(allowed("journal")&&storage.getQueue().remainingCapacity()>4)try{storage.execute(()->{try{journal.record(event,action);}catch(RuntimeException ignored){}});}catch(RejectedExecutionException ignored){}}
    private boolean action(String action,String arg){
        if(!active())return false;
        switch(action){
            case "curious":curiousUntil=SystemClock.elapsedRealtime()+3500;return true;
            case "look":return overlay&&!foreground&&FloatingVisionService.look(arg);
            case "vibrate":try{return vibrate(Long.parseLong(arg));}catch(Exception ignored){return false;}
            case "notify":return notifyOwner(arg);
            case "speak":return say(arg);
            default:return false;
        }
    }
    private boolean vibrate(long ms){
        long now=SystemClock.elapsedRealtime();if(!allowed("haptic")||!active()||ms<20||ms>400||lastVibrate!=0&&now-lastVibrate<10000)return false;
        try{Vibrator v=Build.VERSION.SDK_INT>=31?c.getSystemService(VibratorManager.class).getDefaultVibrator():c.getSystemService(Vibrator.class);if(v==null||!v.hasVibrator())return false;v.vibrate(VibrationEffect.createOneShot(ms,VibrationEffect.DEFAULT_AMPLITUDE));lastVibrate=now;return true;}catch(RuntimeException e){return false;}
    }
    private boolean notifyOwner(String message){
        long now=SystemClock.elapsedRealtime();if(!allowed("notifications")||!active()||message.isEmpty()||message.length()>160||lastNotify!=0&&now-lastNotify<60000)return false;
        try{NotificationManager n=c.getSystemService(NotificationManager.class);if(n==null||!n.areNotificationsEnabled())return false;
            n.createNotificationChannel(new NotificationChannel(CHANNEL,"FUTUREO · mensajes",NotificationManager.IMPORTANCE_DEFAULT));
            NotificationChannel channel=n.getNotificationChannel(CHANNEL);if(channel==null||channel.getImportance()==NotificationManager.IMPORTANCE_NONE)return false;
            PendingIntent open=PendingIntent.getActivity(c,81,FloatingFaceService.openIntent(c),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            n.notify(1381,new Notification.Builder(c,CHANNEL).setSmallIcon(R.drawable.robot_launcher).setContentTitle("FUTUREO").setContentText(message).setStyle(new Notification.BigTextStyle().bigText(message)).setAutoCancel(true).setContentIntent(open).build());lastNotify=now;return true;
        }catch(RuntimeException e){return false;}
    }
    private boolean say(String text){
        long now=SystemClock.elapsedRealtime();if(!allowed("speech")||!active()||inCall()||text.isEmpty()||text.length()>240||lastSpeak!=0&&now-lastSpeak<10000)return false;
        if(!foreground){if(!FloatingFaceService.say(text))return false;lastSpeak=now;return true;}
        stopSpeech();lastSpeak=now;final int generation=++speechGeneration;
        try{tts=new TextToSpeech(c,status->main.post(()->{
            if(generation!=speechGeneration||tts==null)return;
            if(status!=TextToSpeech.SUCCESS||!foreground||!active()||!allowed("speech")||inCall()){stopSpeech();return;}
            try{Set<Voice> voices=tts.getVoices();Voice best=null;if(voices!=null)for(Voice v:voices)if("es".equals(v.getLocale().getLanguage())&&!v.isNetworkConnectionRequired()&&(v.getFeatures()==null||!v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED))){if(best==null||"EC".equals(v.getLocale().getCountry()))best=v;}
                if(best==null||tts.setVoice(best)!=TextToSpeech.SUCCESS){stopSpeech();return;}
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener(){@Override public void onStart(String id){}@Override public void onDone(String id){main.post(()->{if(generation==speechGeneration)stopSpeech();});}@Override public void onError(String id){onDone(id);}});
                if(tts.speak(text,TextToSpeech.QUEUE_FLUSH,null,"body-"+generation)==TextToSpeech.ERROR)stopSpeech();
            }catch(RuntimeException e){stopSpeech();}
        }));main.postDelayed(()->{if(generation==speechGeneration)stopSpeech();},20000);return true;}catch(RuntimeException e){stopSpeech();return false;}
    }
    private void stopSpeech(){speechGeneration++;if(tts!=null){try{tts.stop();tts.shutdown();}catch(RuntimeException ignored){}tts=null;}}
    private boolean torch(long ms){
        long now=SystemClock.elapsedRealtime();if(!foreground||!active()||!allowed("torch")||c.checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED||ms<200||ms>1500||lastTorch!=0&&now-lastTorch<10000)return false;
        try{torchOff();torchManager=c.getSystemService(CameraManager.class);if(torchManager==null)return false;for(String id:torchManager.getCameraIdList()){
            CameraCharacteristics info=torchManager.getCameraCharacteristics(id);if(Boolean.TRUE.equals(info.get(CameraCharacteristics.FLASH_INFO_AVAILABLE))){
                torchManager.setTorchMode(id,true);torchId=id;lastTorch=now;main.postDelayed(this::torchOff,ms);return true;}
        }}catch(Exception ignored){}return false;
    }
    private void torchOff(){if(torchManager!=null&&torchId!=null)try{torchManager.setTorchMode(torchId,false);}catch(Exception ignored){}torchId=null;}
    private void requestPosition(){main.post(()->{if(foreground&&active()&&allowed("location")){lastPositionRequest=SystemClock.elapsedRealtime();position.sync(true);}});}
    private JSONObject location(){
        if(!foreground||!active()||!allowed("location"))return obj("ok",false,"error","Ubicación no autorizada o aplicación no visible");
        requestPosition();return position.snapshot();
    }
    private JSONObject schedule(JSONObject arg){
        try{return obj("ok",tasks.add(arg.getString("id"),arg.getLong("delayMs"),arg.getString("operation"),arg.optString("arg","")));}
        catch(Exception e){return obj("ok",false,"error","Tarea inválida");}
    }
    void discoverDevices(Activity a){if(foreground&&active()&&resources.allowHeavy()){devices.scan();devices.consent(a);}}
    void authorizePeripheral(Activity a,JSONObject arg){if(foreground&&active())peripheral.authorize(a,arg);}
    void memoryRestored(){
        lifeGeneration++;memoryGeneration++;headlessState=new JSONObject();savedState="";stateLoaded=false;reloadMemory();
    }
    private void reloadMemory(){final long ticket=memoryGeneration;try{storage.execute(()->{JSONObject restored=new JSONObject();try{restored=new JSONObject(PersonalStore.get(c).knowledge("runtime.headless.state"));}catch(Exception ignored){}final JSONObject value=restored;main.post(()->{if(ticket==memoryGeneration){headlessState=value;savedState=value.toString();stateLoaded=true;}});});}catch(RejectedExecutionException e){main.postDelayed(this::reloadMemory,1000);}}
    JSONObject status(){
        BodyProgram p=program;return obj("bodyApi",2,"devices",devices.status(),"resources",resources.status(),"tasks",tasks.count(),"peripheral",foreground?peripheral.inventory():peripheral.result(),"headless",headless.status(),"signals",SignalBuffers.status(),"inference",neural.result(),"revision",p==null?0:p.revision,"programStatus",update,"active",active(),"foreground",foreground,"overlay",overlay,"ticks",ticks,"actions",actions,"sensors",sensorSnapshot(),"grants",obj("haptic",allowed("haptic"),"speech",allowed("speech"),"notifications",allowed("notifications"),"location",allowed("location"),"torch",allowed("torch"),"journal",allowed("journal")),"systemPermissions",obj("approximateLocation",c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED,"notifications",c.getSystemService(NotificationManager.class)!=null&&c.getSystemService(NotificationManager.class).areNotificationsEnabled(),"camera",c.checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED),"operations",new JSONArray(Arrays.asList("body.status","body.sensors","body.location","body.model","body.journal","body.vibrate","body.speak","body.notify","body.torch","body.infer","body.inference","body.knowledge.get","body.knowledge.put","body.peripheral.inventory","body.peripheral.read","body.peripheral.result","body.peripheral.authorize","body.device.status","body.device.execute","body.motor.pulse","body.schedule","body.schedule.count")));
    }
    JSONObject request(String op,JSONObject arg,boolean visible){
        if("body.status".equals(op))return status();
        if(!visible||!foreground)return obj("ok",false,"error","La pantalla principal debe estar visible para órdenes directas");
        if("body.sensors".equals(op))return sensorSnapshot();
        if("body.location".equals(op))return location();
        if("body.inference".equals(op))return neural.result();
        if("body.infer".equals(op))return active()&&resources.allowHeavy()?neural.request(arg):obj("ok",false,"error","Cuerpo en pausa o recursos insuficientes");
        if("body.device.status".equals(op))return devices.status();
        if("body.device.execute".equals(op))return active()&&resources.allowHeavy()?devices.execute(arg):obj("ok",false,"error","Cuerpo en pausa");
        if("body.peripheral.inventory".equals(op))return peripheral.inventory();
        if("body.peripheral.result".equals(op))return peripheral.result();
        if("body.motor.pulse".equals(op))return active()&&resources.allowHeavy()?peripheral.motor(arg):obj("ok",false,"error","Cuerpo en pausa");
        if("body.peripheral.read".equals(op))return active()&&resources.allowHeavy()?peripheral.request(arg):obj("ok",false,"error","Cuerpo en pausa");
        if("body.schedule.count".equals(op))return obj("ok",true,"count",tasks.count());
        if("body.schedule".equals(op))return active()?schedule(arg):obj("ok",false,"error","Cuerpo en pausa");
        if("body.knowledge.get".equals(op)||"body.knowledge.put".equals(op)){try{String key="brain."+arg.getString("key");PersonalStore memory=PersonalStore.get(c);if(op.endsWith(".get"))return obj("ok",true,"value",new JSONTokener(memory.knowledge(key)).nextValue());Object value=arg.get("value");memory.knowledge(key,value instanceof String?JSONObject.quote((String)value):value.toString());return obj("ok",true);}catch(Exception e){return obj("ok",false,"error","Memoria no disponible");}}
        if("body.journal".equals(op)){if(!allowed("journal"))return obj("ok",false,"error","Diario no autorizado");return obj("ok",true,"events",journal.recent(arg.optInt("limit",50)));}
        if("body.model".equals(op)){try{BodyProgram p=program;BodyProgram.Model m=p==null?null:p.models.get(arg.getString("id"));if(m==null)throw new IllegalArgumentException("Modelo no disponible");JSONArray a=arg.getJSONArray("features");if(a.length()>32)throw new IllegalArgumentException("Dimensión");double[] x=new double[a.length()];for(int i=0;i<x.length;i++)x[i]=a.getDouble(i);return obj("ok",true,"score",m.evaluate(x),"kind","linear-feature-model");}catch(Exception e){return obj("ok",false,"error","Modelo o entradas incompatibles");}}
        String grant="",text=arg.optString("text","");long ms=arg.optLong("ms",200);
        switch(op){case "body.vibrate":grant="haptic";break;case "body.speak":grant="speech";break;case "body.notify":grant="notifications";break;case "body.torch":grant="torch";break;default:return obj("ok",false,"error","Operación no disponible en pantalla principal");}
        if(!allowed(grant))return obj("ok",false,"error","Capacidad no autorizada");
        main.post(()->{if(!foreground)return;boolean ok=false;switch(op){case "body.vibrate":ok=vibrate(ms);break;case "body.speak":ok=say(text);break;case "body.notify":ok=notifyOwner(text);break;case "body.torch":ok=torch(ms);break;}if(ok)record("owner-brain-command",op);});
        return obj("ok",true,"queued",true);
    }

}
