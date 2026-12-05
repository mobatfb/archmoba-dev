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
import android.widget.Toast;
import java.util.Collections;

/** Explicit, non-sticky camera session. Images stay in memory and are immediately released. */
public final class FloatingVisionService extends Service {
    static final int OFF=0,FRONT=1,REAR=2,STARTING=3;
    private static final String CHANNEL="robot-floating-vision";
    private static final int ID=1302;
    private static final String STOP="com.archmoba.robotruntime.VISION_STOP";
    private static FloatingVisionService instance;
    private static boolean hostVisible=true;
    private static volatile int status=OFF;
    private static volatile long lastFrame=0;
    private static volatile String description="Cámara apagada";
    private final Handler ui=new Handler(Looper.getMainLooper());
    private NotificationManager notifications;
    private CameraDevice camera;
    private CameraCaptureSession session;
    private ImageReader reader;
    private int mode=FRONT, generation=0, attempts=0;
    private boolean armed=false,opening=false,registered=false,stopping=false,scheduled=false;
    private long openedAt;
    private final Runnable openTask=()->{scheduled=false;open();};
    private void scheduleOpen(long delay){ui.removeCallbacks(openTask);scheduled=true;ui.postDelayed(openTask,delay);}
    private void cancelOpen(){ui.removeCallbacks(openTask);scheduled=false;}
    private final Runnable check=new Runnable(){@Override public void run(){
        if(!armed||stopping)return;
        if(!allowed()){shutdown("Cámara apagada · permiso, descanso o bloqueo");return;}
        if(!hostVisible){
            if((opening||camera!=null)&&SystemClock.elapsedRealtime()-openedAt>10000&&(lastFrame==0||SystemClock.elapsedRealtime()-lastFrame>4000)){retry("La cámara no entregó imágenes");}
            else if(!opening&&camera==null&&!scheduled)scheduleOpen(350);
        }
        ui.postDelayed(this,1000);
    }};
    private final BroadcastReceiver screen=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent i){if(Intent.ACTION_SCREEN_OFF.equals(i.getAction()))shutdown("Cámara apagada · pantalla bloqueada");}};
    static int state(){int s=status;if((s==FRONT||s==REAR)&&SystemClock.elapsedRealtime()-lastFrame>4000)return STARTING;return s;}
    static String detail(){if((status==FRONT||status==REAR)&&state()==STARTING)return "Cámara · sin imágenes recientes";return description;}
    static boolean start(Context c,int choice){
        try{c.startForegroundService(new Intent(c,FloatingVisionService.class).putExtra("camera",choice));return true;}catch(RuntimeException e){return false;}
    }
    static void stop(Context c){if(instance!=null)instance.shutdown("Cámara apagada");else c.stopService(new Intent(c,FloatingVisionService.class));}
    static void hostVisible(boolean value){hostVisible=value;if(instance!=null)instance.sync();}
    @Override public void onCreate(){
        super.onCreate();instance=this;notifications=getSystemService(NotificationManager.class);
        NotificationChannel ch=new NotificationChannel(CHANNEL,"Visión flotante",NotificationManager.IMPORTANCE_LOW);ch.setDescription("Cámara autorizada del robot. Permite detenerla.");notifications.createNotificationChannel(ch);
        IntentFilter filter=new IntentFilter(Intent.ACTION_SCREEN_OFF);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(screen,filter,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(screen,filter);
        registered=true;
    }
    @Override public int onStartCommand(Intent intent,int flags,int id){
        if(intent==null||STOP.equals(intent.getAction())){shutdown("Cámara apagada");return START_NOT_STICKY;}
        if(!hostVisible){shutdown("Abre el robot para autorizar la cámara");return START_NOT_STICKY;}
        try{
            if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED)throw new SecurityException("Permiso de cámara");
            mode=intent.getIntExtra("camera",FRONT)==REAR?REAR:FRONT;stopping=false;armed=true;attempts=0;
            releaseCamera();status=STARTING;description="Visión preparada · abre otra aplicación";
            if(Build.VERSION.SDK_INT>=30)startForeground(ID,notification(),ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA);else startForeground(ID,notification());
            if(!allowed()){shutdown("Cámara apagada · verifica permisos y notificaciones");return START_NOT_STICKY;}
            sync();ui.removeCallbacks(check);ui.postDelayed(check,1000);
        }catch(RuntimeException e){shutdown("Android no autorizó la cámara");Toast.makeText(this,description,Toast.LENGTH_LONG).show();}
        return START_NOT_STICKY;
    }
    private Notification notification(){
        PendingIntent open=PendingIntent.getActivity(this,21,FloatingFaceService.openIntent(this),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        PendingIntent off=PendingIntent.getService(this,22,new Intent(this,FloatingVisionService.class).setAction(STOP),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b=new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.robot_launcher).setContentTitle("ROBOT · Visión flotante").setContentText(description).setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).addAction(new Notification.Action.Builder(null,"Apagar cámara",off).build());
        if(Build.VERSION.SDK_INT>=31)b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        return b.build();
    }
    private boolean allowed(){
        PowerManager p=getSystemService(PowerManager.class);KeyguardManager k=getSystemService(KeyguardManager.class);
        NotificationChannel ch=notifications.getNotificationChannel(CHANNEL);
        return p!=null&&p.isInteractive()&&(k==null||!k.isKeyguardLocked())&&FloatingFaceService.enabled(this)&&Settings.canDrawOverlays(this)&&checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED&&notifications.areNotificationsEnabled()&&ch!=null&&ch.getImportance()!=NotificationManager.IMPORTANCE_NONE&&!BrainFaceState.voiceBlocked(BrainFaceState.read(getSharedPreferences("launcher-face",MODE_PRIVATE)));
    }
    private void publish(int next,String detail){
        if(status==next&&description.equals(detail))return;
        status=next;description=detail;
        if(armed&&!stopping)try{notifications.notify(ID,notification());}catch(RuntimeException ignored){}
    }
    private void sync(){
        if(!armed||stopping)return;
        if(!allowed()){shutdown("Cámara apagada · permiso, descanso o bloqueo");return;}
        cancelOpen();
        if(hostVisible){releaseCamera();attempts=0;publish(STARTING,"Visión preparada · abre otra aplicación");}
        else if(!opening&&camera==null){attempts=0;scheduleOpen(450);}
    }
    private void open(){
        if(!armed||stopping||hostVisible||opening||camera!=null)return;
        if(!allowed()){shutdown("Cámara apagada · permiso, descanso o bloqueo");return;}
        final int token=++generation;
        opening=true;openedAt=SystemClock.elapsedRealtime();lastFrame=0;
        publish(STARTING,"Abriendo cámara "+(mode==FRONT?"frontal":"trasera"));
        try{
            CameraManager manager=getSystemService(CameraManager.class);
            String selected=null;CameraCharacteristics chosen=null;
            int facing=mode==FRONT?CameraCharacteristics.LENS_FACING_FRONT:CameraCharacteristics.LENS_FACING_BACK;
            for(String id:manager.getCameraIdList()){CameraCharacteristics c=manager.getCameraCharacteristics(id);Integer lens=c.get(CameraCharacteristics.LENS_FACING);if(lens!=null&&lens==facing){selected=id;chosen=c;break;}}
            if(selected==null||chosen==null){shutdown("No existe la cámara elegida");Toast.makeText(this,description,Toast.LENGTH_LONG).show();return;}
            StreamConfigurationMap map=chosen.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            Size[] sizes=map==null?null:map.getOutputSizes(ImageFormat.YUV_420_888);
            if(sizes==null||sizes.length==0)throw new IllegalStateException("Sin formato YUV");
            Size size=sizes[0];long best=Long.MAX_VALUE;
            for(Size s:sizes){long pixels=(long)s.getWidth()*s.getHeight(),score=Math.abs(pixels-76800L)+(pixels>307200L?100000000L:0);if(score<best){size=s;best=score;}}
            reader=ImageReader.newInstance(size.getWidth(),size.getHeight(),ImageFormat.YUV_420_888,3);
            reader.setOnImageAvailableListener(r->{
                try(Image image=r.acquireLatestImage()){
                    if(image==null||token!=generation||!armed||hostVisible||stopping)return;
                    lastFrame=SystemClock.elapsedRealtime();attempts=0;
                    publish(mode,mode==FRONT?"Cámara frontal activa":"Cámara trasera activa");
                }catch(IllegalStateException ignored){}
            },ui);
            manager.openCamera(selected,new CameraDevice.StateCallback(){
                @Override public void onOpened(CameraDevice device){
                    if(token!=generation||!armed||hostVisible||stopping){device.close();return;}
                    camera=device;opening=false;
                    try{
                        device.createCaptureSession(Collections.singletonList(reader.getSurface()),new CameraCaptureSession.StateCallback(){
                            @Override public void onConfigured(CameraCaptureSession s){
                                if(token!=generation||!armed||hostVisible||stopping){s.close();return;}
                                session=s;
                                try{CaptureRequest.Builder request=device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);request.addTarget(reader.getSurface());s.setRepeatingRequest(request.build(),null,ui);}
                                catch(CameraAccessException|RuntimeException e){retry("No se pudo iniciar captura");}
                            }
                            @Override public void onConfigureFailed(CameraCaptureSession s){s.close();if(token==generation)retry("Configuración de cámara incompatible");}
                        },ui);
                    }catch(CameraAccessException|RuntimeException e){retry("No se pudo abrir la sesión");}
                }
                @Override public void onDisconnected(CameraDevice device){device.close();if(token==generation)retry("Cámara ocupada o desconectada");}
                @Override public void onError(CameraDevice device,int error){device.close();if(token==generation)retry("Android no pudo abrir la cámara ("+error+")");}
            },ui);
        }catch(CameraAccessException|RuntimeException e){retry("No se pudo abrir la cámara");}
    }
    private void retry(String reason){
        releaseCamera();if(!armed||stopping||hostVisible)return;
        if(++attempts>3){shutdown(reason+" · vuelve a activar la visión");Toast.makeText(this,description,Toast.LENGTH_LONG).show();return;}
        publish(STARTING,reason+" · reintentando");scheduleOpen(1000L*attempts);
    }
    private void releaseCamera(){
        generation++;opening=false;lastFrame=0;
        if(session!=null){try{session.close();}catch(RuntimeException ignored){}session=null;}
        if(camera!=null){try{camera.close();}catch(RuntimeException ignored){}camera=null;}
        if(reader!=null){try{reader.close();}catch(RuntimeException ignored){}reader=null;}
    }
    private void shutdown(String why){
        if(stopping)return;stopping=true;armed=false;ui.removeCallbacksAndMessages(null);releaseCamera();status=OFF;description=why;stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();
    }
    @Override public void onDestroy(){armed=false;stopping=true;ui.removeCallbacksAndMessages(null);releaseCamera();status=OFF;if(registered)try{unregisterReceiver(screen);}catch(IllegalArgumentException ignored){}if(instance==this)instance=null;stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();}
    @Override public IBinder onBind(Intent intent){return null;}
}
