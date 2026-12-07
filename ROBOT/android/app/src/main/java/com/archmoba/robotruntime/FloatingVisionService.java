package com.archmoba.robotruntime;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.graphics.ImageFormat;
import android.hardware.camera2.*;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.os.*;
import android.provider.Settings;
import android.util.Size;
import java.nio.ByteBuffer;
import java.util.Collections;
import org.json.JSONObject;

/** Owner-authorized, local camera attention. No image is stored or transmitted. */
public final class FloatingVisionService extends Service {
    static final int OFF=0,FRONT=1,REAR=2,STARTING=3;
    static final String ASKED="asked",ENABLED="enabled";
    private static final String CHANNEL="robot-floating-vision";
    private static final int ID=1302;
    private static final String STOP="com.archmoba.robotruntime.VISION_STOP";
    private static FloatingVisionService instance;
    private static boolean hostVisible=true,launchRequested=false;
    private static volatile int status=OFF;
    private static volatile long lastFrame=0;
    private static volatile String description="Cámara apagada";
    private static volatile int switches=0;
    private static volatile double motion=0,brightness=0,contrast=0;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final VisionAttention attention=new VisionAttention();
    private final CrossSenseAttention curiosity=new CrossSenseAttention();
    private static volatile long curiousUntil=0;
    private static volatile String acousticReason="sin estímulo acústico";
    private long activeSince=0;
    private NotificationManager notifications;
    private CameraDevice camera;
    private CameraCaptureSession session;
    private ImageReader reader;
    private String frontId,rearId;
    private int mode=REAR,generation=0,attempts=0;
    private boolean armed=false,opening=false,registered=false,stopping=false,scheduled=false;
    private long openedAt,lastSampleAt;
    private final Runnable openTask=()->{scheduled=false;open();};
    private void scheduleOpen(long delay){ui.removeCallbacks(openTask);scheduled=true;ui.postDelayed(openTask,delay);}
    private void cancelOpen(){ui.removeCallbacks(openTask);scheduled=false;}
    static SharedPreferences preferences(Context c){return c.getSharedPreferences("floating-vision-auto",MODE_PRIVATE);}
    static boolean enabled(Context c){return preferences(c).getBoolean(ENABLED,false);}
    static boolean start(Context c){
        if(!enabled(c)||!hostVisible)return false;
        if((instance!=null&&instance.armed&&!instance.stopping)||launchRequested)return true;
        try{launchRequested=true;c.startForegroundService(new Intent(c,FloatingVisionService.class));return true;}
        catch(RuntimeException e){launchRequested=false;return false;}
    }
    static void stop(Context c){if(instance!=null)instance.shutdown("Cámara apagada");else c.stopService(new Intent(c,FloatingVisionService.class));launchRequested=false;}
    static void disable(Context c){preferences(c).edit().putBoolean(ASKED,true).putBoolean(ENABLED,false).apply();stop(c);}
    static void hostVisible(boolean value){hostVisible=value;if(instance!=null)instance.sync();}
    static boolean look(String target){FloatingVisionService s=instance;if(s==null||!s.canObserve()||!s.armed||s.stopping||state()!=s.mode||!s.both())return false;
        long now=SystemClock.elapsedRealtime();if(now-s.activeSince<4000||s.curiosity.holding(now))return false;
        int next="front".equals(target)?FRONT:"rear".equals(target)?REAR:"other".equals(target)?(s.mode==FRONT?REAR:FRONT):OFF;
        if(next==OFF)return false;if(next!=s.mode)s.switchCamera("orden del programa");return true;}
    static boolean curious(){return SystemClock.elapsedRealtime()<curiousUntil;}
    static void heard(int side,float confidence,float level){FloatingVisionService s=instance;if(s!=null)s.onSound(side,confidence,level);}
    static void quiet(){FloatingVisionService s=instance;if(s!=null)s.curiosity.quiet(SystemClock.elapsedRealtime());}
    private void onSound(int side,float confidence,float level){
        if(!armed||stopping||!canObserve())return;
        long now=SystemClock.elapsedRealtime();
        int current=mode==FRONT?SoundBearing.FRONT:SoundBearing.REAR;
        BodyProgram policy=BodyRuntime.program();if(policy!=null)curiosity.configure(policy.soundLevel,policy.soundConfidence,policy.soundCooldown,policy.soundHold,policy.soundExplore);
        CrossSenseAttention.Decision d=curiosity.sound(now,side,confidence,level,current,state()==mode,activeSince,motion,both());
        if(!d.engage)return;
        curiousUntil=now+3500;acousticReason=d.reason;
        if(d.target!=current)switchCamera(d.reason);else if(state()==mode)publish(mode,"Cámara "+cameraName()+" activa · "+d.reason);
    }
    static int state(){int s=status;if((s==FRONT||s==REAR)&&SystemClock.elapsedRealtime()-lastFrame>4000)return STARTING;return s;}
    static String detail(){if((status==FRONT||status==REAR)&&state()==STARTING)return "Cámara · sin imágenes recientes";return description;}
    static JSONObject snapshot(){
        JSONObject j=new JSONObject();try{int s=state();j.put("state",s==FRONT?"front":s==REAR?"rear":s==STARTING?"waiting":"off");j.put("detail",detail());j.put("switches",switches);j.put("motion",motion);j.put("brightness",brightness);j.put("contrast",contrast);j.put("curious",curious());j.put("acousticReason",acousticReason);}catch(Exception ignored){}return j;
    }
    private final Runnable check=new Runnable(){@Override public void run(){
        if(!armed||stopping)return;
        if(!authorized()){shutdown("Cámara apagada · permiso retirado");return;}
        if(!canObserve()){pauseCapture(pauseReason());}
        else{
            if((opening||camera!=null)&&SystemClock.elapsedRealtime()-openedAt>10000&&(lastFrame==0||SystemClock.elapsedRealtime()-lastFrame>4000))retry("Sin imágenes recientes");
            else if(!opening&&camera==null&&!scheduled)scheduleOpen(350);
        }
        ui.postDelayed(this,1000);
    }};
    private final BroadcastReceiver screen=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent i){
        if(Intent.ACTION_SCREEN_OFF.equals(i.getAction()))pauseCapture("Visión pausada · pantalla bloqueada");else sync();
    }};
    private final SharedPreferences.OnSharedPreferenceChangeListener brainChanges=(prefs,key)->{if(BrainFaceState.KEY.equals(key))ui.post(()->sync());};
    @Override public void onCreate(){
        super.onCreate();instance=this;notifications=getSystemService(NotificationManager.class);
        NotificationChannel ch=new NotificationChannel(CHANNEL,"Visión autónoma",NotificationManager.IMPORTANCE_LOW);
        ch.setDescription("Cámara autorizada del robot; puedes desactivarla.");notifications.createNotificationChannel(ch);
        IntentFilter filter=new IntentFilter();filter.addAction(Intent.ACTION_SCREEN_OFF);filter.addAction(Intent.ACTION_SCREEN_ON);filter.addAction(Intent.ACTION_USER_PRESENT);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(screen,filter,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(screen,filter);
        registered=true;getSharedPreferences("launcher-face",MODE_PRIVATE).registerOnSharedPreferenceChangeListener(brainChanges);
    }
    @Override public int onStartCommand(Intent intent,int flags,int id){
        launchRequested=false;
        if(intent==null){shutdown("Cámara apagada");return START_NOT_STICKY;}
        if(STOP.equals(intent.getAction())){disable(this);return START_NOT_STICKY;}
        if(!hostVisible||!enabled(this)){shutdown("Abre el robot para autorizar visión");return START_NOT_STICKY;}
        if(armed&&!stopping)return START_NOT_STICKY;
        try{
            if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED)throw new SecurityException("Permiso de cámara");
            stopping=false;armed=true;attempts=0;switches=0;mode=REAR;
            status=STARTING;description="Visión autónoma preparada";
            if(Build.VERSION.SDK_INT>=30)startForeground(ID,notification(),ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA);else startForeground(ID,notification());
            if(!authorized()){shutdown("Cámara apagada · verifica permisos y notificaciones");return START_NOT_STICKY;}
            discover();
            if(frontId==null&&rearId==null){shutdown("No hay cámara disponible");return START_NOT_STICKY;}
            if(rearId==null)mode=FRONT;
            sync();ui.removeCallbacks(check);ui.postDelayed(check,1000);
        }catch(CameraAccessException|RuntimeException e){shutdown("Android no autorizó la cámara");}
        return START_NOT_STICKY;
    }
    private Notification notification(){
        PendingIntent open=PendingIntent.getActivity(this,21,FloatingFaceService.openIntent(this),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        PendingIntent off=PendingIntent.getService(this,22,new Intent(this,FloatingVisionService.class).setAction(STOP),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b=new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.robot_launcher).setContentTitle("ROBOT · Visión autónoma").setContentText(description).setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).addAction(new Notification.Action.Builder(null,"Desactivar visión",off).build());
        if(Build.VERSION.SDK_INT>=31)b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);return b.build();
    }
    private boolean authorized(){
        NotificationChannel ch=notifications.getNotificationChannel(CHANNEL);
        return enabled(this)&&FloatingFaceService.enabled(this)&&Settings.canDrawOverlays(this)&&checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED&&notifications.areNotificationsEnabled()&&ch!=null&&ch.getImportance()!=NotificationManager.IMPORTANCE_NONE;
    }
    private boolean unlocked(){PowerManager p=getSystemService(PowerManager.class);KeyguardManager k=getSystemService(KeyguardManager.class);return p!=null&&p.isInteractive()&&(k==null||!k.isKeyguardLocked());}
    private boolean brainBlocked(){return BrainFaceState.voiceBlocked(BrainFaceState.read(getSharedPreferences("launcher-face",MODE_PRIVATE)));}
    private boolean canObserve(){return authorized()&&unlocked()&&!hostVisible&&!brainBlocked()&&!CompanionEnergy.low(this);}
    private String pauseReason(){if(!unlocked())return "Visión pausada · pantalla bloqueada";if(brainBlocked())return "Visión pausada · cerebro en descanso o pausa";if(CompanionEnergy.low(this))return "Visión pausada · protección de batería";return "Visión autónoma preparada · aplicación principal";}
    private void publish(int next,String detail){
        if(status==next&&description.equals(detail))return;
        status=next;description=detail;
        if(armed&&!stopping)try{notifications.notify(ID,notification());}catch(RuntimeException ignored){}
    }
    private void pauseCapture(String why){
        if(!armed||stopping)return;
        cancelOpen();if(camera!=null||reader!=null||opening)releaseCamera();
        attempts=0;curiosity.reset();curiousUntil=0;activeSince=0;publish(OFF,why);
    }
    private void sync(){
        if(!armed||stopping)return;
        if(!authorized()){shutdown("Cámara apagada · permiso retirado");return;}
        if(!canObserve()){pauseCapture(pauseReason());return;}
        if(!opening&&camera==null&&!scheduled){publish(STARTING,"Preparando visión autónoma");scheduleOpen(450);}
    }
    private void discover() throws CameraAccessException {
        frontId=null;rearId=null;CameraManager manager=getSystemService(CameraManager.class);
        for(String id:manager.getCameraIdList()){
            CameraCharacteristics c=manager.getCameraCharacteristics(id);Integer lens=c.get(CameraCharacteristics.LENS_FACING);
            StreamConfigurationMap map=c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            Size[] sizes=map==null?null:map.getOutputSizes(ImageFormat.YUV_420_888);
            if(lens==null||sizes==null||sizes.length==0)continue;
            if(lens==CameraCharacteristics.LENS_FACING_FRONT&&frontId==null)frontId=id;
            if(lens==CameraCharacteristics.LENS_FACING_BACK&&rearId==null)rearId=id;
        }
    }
    private boolean both(){return frontId!=null&&rearId!=null;}
    private String cameraName(){return mode==FRONT?"frontal":"trasera";}
    private void switchCamera(String reason){
        if(!both()||!armed||stopping||!canObserve())return;
        releaseCamera();mode=mode==FRONT?REAR:FRONT;switches++;attempts=0;
        publish(STARTING,"Explorando "+cameraName()+" · "+reason);scheduleOpen(650);
    }
    private void open(){
        if(!armed||stopping||opening||camera!=null)return;
        if(!canObserve()){sync();return;}
        final int token=++generation;
        opening=true;openedAt=SystemClock.elapsedRealtime();lastFrame=0;lastSampleAt=0;attention.reset(openedAt);
        publish(STARTING,"Abriendo cámara "+cameraName());
        try{
            CameraManager manager=getSystemService(CameraManager.class);
            String selected=mode==FRONT?frontId:rearId;
            if(selected==null)throw new IllegalStateException("Cámara no disponible");
            CameraCharacteristics chosen=manager.getCameraCharacteristics(selected);
            StreamConfigurationMap map=chosen.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            Size[] sizes=map==null?null:map.getOutputSizes(ImageFormat.YUV_420_888);
            if(sizes==null||sizes.length==0)throw new IllegalStateException("Sin formato YUV");
            Size size=sizes[0];long best=Long.MAX_VALUE;
            for(Size s:sizes){long pixels=(long)s.getWidth()*s.getHeight(),score=Math.abs(pixels-76800L)+(pixels>307200L?100000000L:0);if(score<best){size=s;best=score;}}
            reader=ImageReader.newInstance(size.getWidth(),size.getHeight(),ImageFormat.YUV_420_888,3);
            reader.setOnImageAvailableListener(r->{
                boolean explore=false;String reason="";
                try(Image image=r.acquireLatestImage()){
                    if(image==null||token!=generation||!armed||stopping||!canObserve())return;
                    long now=SystemClock.elapsedRealtime();if(lastFrame==0)activeSince=now;lastFrame=now;attempts=0;
                    publish(mode,"Cámara "+cameraName()+" activa · "+(curious()?acousticReason:"autónoma"));
                    if(now-lastSampleAt>=500){
                        lastSampleAt=now;SignalBuffers.image(image);byte[] sample=sampleLuma(image);
                        if(sample!=null){
                            BodyProgram policy=BodyRuntime.program();if(policy!=null)attention.configure(policy.visionDwell,policy.visionIdle,policy.visionMax,policy.visionMotion);
                            VisionAttention.Result result=attention.observe(sample,now);
                            motion=result.motion;brightness=result.brightness;contrast=result.contrast;
                            final double observedMotion=motion,observedBrightness=brightness,observedContrast=contrast;
                            ui.post(()->{if(token==generation&&canObserve()){BodyRuntime.event("visual.motion",observedMotion);BodyRuntime.event("visual.brightness",observedBrightness);BodyRuntime.event("visual.contrast",observedContrast);}});
                            explore=both()&&result.switchNow&&!curiosity.holding(now);reason=result.reason;
                        }
                    }
                }catch(RuntimeException ignored){}
                if(explore&&token==generation)switchCamera(reason);
            },ui);
            manager.openCamera(selected,new CameraDevice.StateCallback(){
                @Override public void onOpened(CameraDevice device){
                    if(token!=generation||!armed||stopping||!canObserve()){device.close();if(token==generation){opening=false;sync();}return;}
                    camera=device;opening=false;
                    try{
                        device.createCaptureSession(Collections.singletonList(reader.getSurface()),new CameraCaptureSession.StateCallback(){
                            @Override public void onConfigured(CameraCaptureSession s){
                                if(token!=generation||!armed||stopping||!canObserve()){s.close();if(token==generation)sync();return;}
                                session=s;
                                try{
                                    CaptureRequest.Builder request=device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);request.addTarget(reader.getSurface());
                                    android.util.Range<Integer>[] rates=chosen.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES);
                                    android.util.Range<Integer> low=null;
                                    if(rates!=null)for(android.util.Range<Integer> rate:rates){if(rate.getUpper()>=5&&(low==null||rate.getUpper()<low.getUpper()))low=rate;}
                                    if(low!=null)request.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE,low);
                                    s.setRepeatingRequest(request.build(),null,ui);
                                }catch(CameraAccessException|RuntimeException e){retry("No se pudo iniciar captura");}
                            }
                            @Override public void onConfigureFailed(CameraCaptureSession s){s.close();if(token==generation)retry("Configuración de cámara incompatible");}
                        },ui);
                    }catch(CameraAccessException|RuntimeException e){retry("No se pudo abrir la sesión");}
                }
                @Override public void onDisconnected(CameraDevice device){device.close();if(token==generation)retry("Cámara ocupada o desconectada");}
                @Override public void onError(CameraDevice device,int error){device.close();if(token==generation)retry("Cámara no disponible ("+error+")");}
            },ui);
        }catch(CameraAccessException|RuntimeException e){retry("No se pudo abrir la cámara");}
    }
    private static byte[] sampleLuma(Image image){
        Image.Plane plane=image.getPlanes()[0];ByteBuffer b=plane.getBuffer();int base=b.position(),limit=b.limit(),w=image.getWidth(),h=image.getHeight(),row=plane.getRowStride(),pixel=plane.getPixelStride();
        byte[] out=new byte[VisionAttention.SIDE*VisionAttention.SIDE];int index=0;
        for(int y=0;y<VisionAttention.SIDE;y++)for(int x=0;x<VisionAttention.SIDE;x++){
            int sy=Math.min(h-1,(2*y+1)*h/(2*VisionAttention.SIDE)),sx=Math.min(w-1,(2*x+1)*w/(2*VisionAttention.SIDE));
            long at=(long)base+(long)sy*row+(long)sx*pixel;if(at<base||at>=limit)return null;out[index++]=b.get((int)at);
        }
        return out;
    }
    private void retry(String reason){
        releaseCamera();if(!armed||stopping||!canObserve()){sync();return;}
        attempts++;
        if(both()&&attempts%2==0){mode=mode==FRONT?REAR:FRONT;switches++;}
        long delay=attempts>=4?30000:1000L*attempts;
        publish(STARTING,reason+" · reintento automático");scheduleOpen(delay);
    }
    private void releaseCamera(){
        SignalBuffers.clearImage();
        generation++;opening=false;lastFrame=0;activeSince=0;lastSampleAt=0;attention.clear();motion=brightness=contrast=0;
        if(session!=null){try{session.close();}catch(RuntimeException ignored){}session=null;}
        if(camera!=null){try{camera.close();}catch(RuntimeException ignored){}camera=null;}
        if(reader!=null){try{reader.close();}catch(RuntimeException ignored){}reader=null;}
    }
    private void shutdown(String why){
        if(stopping)return;stopping=true;armed=false;cancelOpen();ui.removeCallbacksAndMessages(null);releaseCamera();status=OFF;curiousUntil=0;curiosity.reset();description=why;stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();
    }
    @Override public void onDestroy(){
        armed=false;stopping=true;launchRequested=false;cancelOpen();ui.removeCallbacksAndMessages(null);releaseCamera();status=OFF;
        getSharedPreferences("launcher-face",MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(brainChanges);
        if(registered)try{unregisterReceiver(screen);}catch(IllegalArgumentException ignored){}
        if(instance==this)instance=null;stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent){return null;}
}
