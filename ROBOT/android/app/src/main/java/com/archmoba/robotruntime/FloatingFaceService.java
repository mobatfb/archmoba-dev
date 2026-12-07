package com.archmoba.robotruntime;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.*;
import android.hardware.display.DisplayManager;
import android.os.*;
import android.provider.Settings;
import android.util.AtomicFile;
import android.view.*;
import android.widget.Toast;
import android.Manifest;
import android.content.pm.PackageManager;
import java.io.*;

/** Animated companion overlay; signed brain and identity remain independent. */
public final class FloatingFaceService extends Service {
    static final String PREFS="floating-face", ENABLED="enabled", ASKED="asked";
    static final String STOP="com.archmoba.robotruntime.FLOAT_STOP";
    static final String OPEN="com.archmoba.robotruntime.FLOAT_OPEN";
    static final String VOICE_START="com.archmoba.robotruntime.VOICE_START",VOICE_STOP="com.archmoba.robotruntime.VOICE_STOP";
    private BodyRuntime body;private CompanionVoice voice;private String voiceStatus="Micrófono apagado";private NotificationManager notifications;private boolean micForeground=false,voiceLaunchPending=false;
    private static final String CHANNEL="robot-floating-face";
    private static final int NOTIFICATION=1301;
    private static FloatingFaceService instance;
    private static boolean hostVisible=false;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private WindowManager wm; private Context windowContext;
    private FaceBubble bubble; private WindowManager.LayoutParams lp;
    private SharedPreferences prefs,faces;
    private boolean added=false,dragging=false,touching=false,receiverRegistered=false;
    private float xFraction=.94f,yFraction=.42f;
    private float downX,downY;
    private int startX,startY,slop,size,maxX,maxY;
    private String loadedRevision=null;
    private Bitmap loadedBitmap;
    private final Runnable check=new Runnable(){@Override public void run(){sync();if(instance==FloatingFaceService.this)handler.postDelayed(this,3000);}};
    private final BroadcastReceiver screen=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent i){if(Intent.ACTION_SCREEN_OFF.equals(i.getAction())){if(voice!=null)voice.pause("Audición pausada · pantalla bloqueada");if(body!=null)body.overlay(false);detach();}else sync();}};
    private final SharedPreferences.OnSharedPreferenceChangeListener faceChanges=(p,k)->{if("faceRevision".equals(k)||"name".equals(k)||BrainFaceState.KEY.equals(k)||BrainFaceState.REST_REV.equals(k)){handler.post(()->{if(instance==this){refreshFace();sync();}});}};
    static SharedPreferences settings(Context c){return c.getSharedPreferences(PREFS,Context.MODE_PRIVATE);}
    static boolean enabled(Context c){return settings(c).getBoolean(ENABLED,false);}
    static boolean startIfAllowed(Context c){
        if(!enabled(c)||!Settings.canDrawOverlays(c))return false;
        try{c.startForegroundService(new Intent(c,FloatingFaceService.class));return true;}
        catch(RuntimeException e){return false;}
    }
    static SharedPreferences voicePreferences(Context c){return c.getSharedPreferences("floating-voice-auto",Context.MODE_PRIVATE);}
    static boolean voiceEnabled(Context c){return voicePreferences(c).getBoolean(ENABLED,false);}
    static String voiceDetail(){return instance==null?"Micrófono apagado":instance.voiceStatus;}
    static org.json.JSONObject voiceSnapshot(){return instance==null||instance.voice==null?new org.json.JSONObject():instance.voice.snapshot();}
    static boolean startVoice(Context c){
        if(!hostVisible||!enabled(c)||!Settings.canDrawOverlays(c)||!voiceEnabled(c))return false;
        if(instance!=null&&(instance.micForeground||instance.voiceLaunchPending))return true;
        try{if(instance!=null)instance.voiceLaunchPending=true;c.startForegroundService(new Intent(c,FloatingFaceService.class).setAction(VOICE_START));return true;}
        catch(RuntimeException e){if(instance!=null)instance.voiceLaunchPending=false;return false;}
    }
    static void disableAutoVoice(Context c){voicePreferences(c).edit().putBoolean(ASKED,true).putBoolean(ENABLED,false).apply();endVoiceSession();}
    static boolean say(String text){FloatingFaceService s=instance;return s!=null&&!hostVisible&&s.micForeground&&s.voiceAllowed()&&!s.voiceInCall()&&s.voice.sayFromBody(text);}
    static void endVoiceSession(){if(instance!=null)instance.disarmVoice("Micrófono apagado");}
    private void disarmVoice(String detail){voiceLaunchPending=false;if(voice!=null)voice.stop(detail);if(micForeground)try{foreground(false);}catch(RuntimeException ignored){micForeground=false;}}
    static void disable(Context c){settings(c).edit().putBoolean(ENABLED,false).apply();FloatingVisionService.stop(c);c.stopService(new Intent(c,FloatingFaceService.class));}
    static void hostVisible(boolean visible){hostVisible=visible;if(instance!=null)instance.sync();}
    static Intent openIntent(Context c){return new Intent(c,MainActivity.class).setAction(OPEN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);}
    private int dp(float n){return Math.round(n*windowContext.getResources().getDisplayMetrics().density);}
    @Override public void onCreate(){
        super.onCreate();instance=this;body=BodyRuntime.get(this);prefs=settings(this);faces=getSharedPreferences("launcher-face",MODE_PRIVATE);
        xFraction=prefs.getFloat("x",.94f);yFraction=prefs.getFloat("y",.42f);
        windowContext=this;
        if(Build.VERSION.SDK_INT>=30){try{android.view.Display d=getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);if(d!=null)windowContext=createDisplayContext(d).createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,null);}catch(RuntimeException ignored){}}
        wm=(WindowManager)windowContext.getSystemService(WINDOW_SERVICE);size=dp(86);slop=ViewConfiguration.get(windowContext).getScaledTouchSlop();
        voice=new CompanionVoice(this,(state,detail)->{
            voiceStatus=detail;if(bubble!=null){bubble.setVoiceState(state);bubble.setContentDescription(faces.getString("name","robot")+" · "+detail+" · "+FloatingVisionService.detail()+" · Toca para abrir o arrastra para mover");}
            if(notifications!=null)try{notifications.notify(NOTIFICATION,notification());}catch(RuntimeException ignored){}
        },()->faces.getString("name","ROBOT"),value->{if(bubble!=null)bubble.setLevel(value);},()->disableAutoVoice(this));
        faces.registerOnSharedPreferenceChangeListener(faceChanges);
        IntentFilter filter=new IntentFilter();filter.addAction(Intent.ACTION_SCREEN_ON);filter.addAction(Intent.ACTION_SCREEN_OFF);filter.addAction(Intent.ACTION_USER_PRESENT);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(screen,filter,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(screen,filter);receiverRegistered=true;
    }
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i!=null&&STOP.equals(i.getAction())){prefs.edit().putBoolean(ENABLED,false).apply();FloatingVisionService.stop(this);detach();stopSelf();return START_NOT_STICKY;}
        if(!enabled(this)||!Settings.canDrawOverlays(this)){stopSelf();return START_NOT_STICKY;}
        try{
            notifications=getSystemService(NotificationManager.class);
            NotificationChannel channel=new NotificationChannel(CHANNEL,"Rostro flotante",NotificationManager.IMPORTANCE_LOW);channel.setDescription("Rostro y estado de voz autorizado");notifications.createNotificationChannel(channel);
            voiceLaunchPending=false;
            if(i!=null&&VOICE_STOP.equals(i.getAction()))disableAutoVoice(this);
            if(i!=null&&VOICE_START.equals(i.getAction())){
                if(hostVisible&&voiceAllowed()){
                    if(!micForeground)foreground(true);
                    voice.arm();
                }else{disarmVoice("Abre el robot para autorizar la audición");foreground(false);}
            }else foreground(micForeground&&voiceAllowed());
            sync();handler.removeCallbacks(check);handler.postDelayed(check,3000);return START_STICKY;
        }catch(RuntimeException e){
            disarmVoice("Android no permitió la audición autónoma");
            try{foreground(false);sync();handler.removeCallbacks(check);handler.postDelayed(check,3000);return START_STICKY;}
            catch(RuntimeException ignored){stopSelf();return START_NOT_STICKY;}
        }
    }
    private Notification notification(){
        PendingIntent open=PendingIntent.getActivity(this,11,openIntent(this),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop=PendingIntent.getService(this,12,new Intent(this,FloatingFaceService.class).setAction(STOP),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        PendingIntent mute=PendingIntent.getService(this,13,new Intent(this,FloatingFaceService.class).setAction(VOICE_STOP),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b=new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.robot_launcher).setContentTitle("ROBOT · Rostro flotante").setContentText(voiceStatus).setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).addAction(new Notification.Action.Builder(null,"Desactivar audición",mute).build()).addAction(new Notification.Action.Builder(null,"Desactivar rostro",stop).build());
        if(Build.VERSION.SDK_INT>=31)b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);return b.build();
    }
    private void foreground(boolean microphone){
        int type=(Build.VERSION.SDK_INT>=34?ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE:0)|(microphone&&Build.VERSION.SDK_INT>=30?ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE:0);
        if(Build.VERSION.SDK_INT>=29)startForeground(NOTIFICATION,notification(),type);else startForeground(NOTIFICATION,notification());
        micForeground=microphone;
    }
    private boolean voiceAllowed(){
        if(!voiceEnabled(this)||checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED||notifications==null||!notifications.areNotificationsEnabled())return false;
        NotificationChannel ch=notifications.getNotificationChannel(CHANNEL);return ch!=null&&ch.getImportance()!=NotificationManager.IMPORTANCE_NONE;
    }
    private boolean voiceInCall(){android.media.AudioManager audio=getSystemService(android.media.AudioManager.class);return audio!=null&&(audio.getMode()==android.media.AudioManager.MODE_IN_CALL||audio.getMode()==android.media.AudioManager.MODE_IN_COMMUNICATION||audio.getMode()==android.media.AudioManager.MODE_RINGTONE);}
    private boolean unlocked(){PowerManager p=getSystemService(PowerManager.class);KeyguardManager k=getSystemService(KeyguardManager.class);return p!=null&&p.isInteractive()&&(k==null||!k.isKeyguardLocked());}
    private void sync(){
        if(instance!=this)return;
        if(!enabled(this)||!Settings.canDrawOverlays(this)){body.overlay(false);detach();stopSelf();return;}
        if(micForeground&&!voiceAllowed())disarmVoice("Audición desactivada · permiso retirado");
        if(!unlocked()){body.overlay(false);voice.pause("Audición pausada · pantalla bloqueada");detach();return;}
        if(hostVisible){body.overlay(false);voice.pause("Audición preparada · aplicación principal");detach();return;}
        body.overlay(notifications!=null&&notifications.areNotificationsEnabled());
        if(micForeground&&voiceAllowed()){
            if(BrainFaceState.voiceBlocked(BrainFaceState.read(faces)))voice.pause("Audición pausada · cerebro en descanso o pausa");
            else if(voiceInCall())voice.pause("Audición pausada · llamada");
            else if(CompanionEnergy.low(this))voice.pause("Audición pausada · protección de batería");
            else voice.resume();
        }
        if(!added)attach();
        else if(!touching){bubble.setContentDescription(faces.getString("name","robot")+" · "+voiceStatus+" · "+FloatingVisionService.detail()+" · Toca para abrir o arrastra para mover");bounds();lp.x=FloatingPosition.pixel(xFraction,maxX);lp.y=FloatingPosition.pixel(yFraction,maxY);updateWindow();}
    }
    private void bounds(){
        int width,height;
        if(Build.VERSION.SDK_INT>=30){
            WindowMetrics m=wm.getCurrentWindowMetrics();android.graphics.Rect b=m.getBounds();android.graphics.Insets ins=m.getWindowInsets().getInsetsIgnoringVisibility(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            width=b.width()-ins.left-ins.right;height=b.height()-ins.top-ins.bottom;
        }else{Point p=new Point();wm.getDefaultDisplay().getSize(p);width=p.x;height=p.y;}
        maxX=Math.max(0,width-size);maxY=Math.max(0,height-size);
    }
    private void attach(){
        if(wm==null)return;
        try{
            bounds();
            bubble=new FaceBubble(windowContext);bubble.setVoiceState(voice.state());
            bubble.setContentDescription("Abrir robot");bubble.setClickable(true);
            bubble.setOnClickListener(v->{try{startActivity(openIntent(this));}catch(RuntimeException ignored){}});
            bubble.setOnTouchListener((v,event)->touch(v,event));
            lp=new WindowManager.LayoutParams(size,size,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT);
            lp.gravity=Gravity.TOP|Gravity.LEFT;
            if(Build.VERSION.SDK_INT>=30){lp.setFitInsetsTypes(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());lp.setFitInsetsIgnoringVisibility(true);}
            lp.x=FloatingPosition.pixel(xFraction,maxX);lp.y=FloatingPosition.pixel(yFraction,maxY);
            loadedRevision=null;refreshFace();wm.addView(bubble,lp);added=true;
        }catch(RuntimeException e){detach();}
    }
    private boolean touch(View v,MotionEvent event){
        if(lp==null)return false;
        switch(event.getActionMasked()){
            case MotionEvent.ACTION_DOWN:
                touching=true;dragging=false;downX=event.getRawX();downY=event.getRawY();startX=lp.x;startY=lp.y;return true;
            case MotionEvent.ACTION_MOVE:{
                if(!touching)return true;
                float dx=event.getRawX()-downX,dy=event.getRawY()-downY;
                if(dragging||FloatingPosition.moved(dx,dy,slop)){
                    dragging=true;lp.x=FloatingPosition.clamp(startX+Math.round(dx),0,maxX);lp.y=FloatingPosition.clamp(startY+Math.round(dy),0,maxY);updateWindow();
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
                if(!touching)return true;
                if(dragging)savePosition();
                else if(!FloatingPosition.moved(event.getRawX()-downX,event.getRawY()-downY,slop))v.performClick();
                touching=false;dragging=false;return true;
            case MotionEvent.ACTION_CANCEL:
                if(dragging)savePosition();touching=false;dragging=false;return true;
            default:return true;
        }
    }
    private void savePosition(){
        if(lp==null)return;
        xFraction=FloatingPosition.fraction(lp.x,maxX);yFraction=FloatingPosition.fraction(lp.y,maxY);
        prefs.edit().putFloat("x",xFraction).putFloat("y",yFraction).apply();
    }
    private void updateWindow(){if(added&&bubble!=null)try{wm.updateViewLayout(bubble,lp);}catch(RuntimeException e){detach();}}
    private void refreshFace(){
        if(bubble==null)return;
        String brainState=BrainFaceState.read(faces);bubble.setBrainState(brainState);
        if(BrainFaceState.voiceBlocked(brainState)&&voice.armed())voice.pause("Audición pausada · cerebro en descanso o pausa");
        boolean rest=BrainFaceState.resting(brainState);
        String imageRevision=rest?faces.getString(BrainFaceState.REST_REV,""):faces.getString("faceRevision",faces.getString("applied",""));
        String revision=brainState+"|"+imageRevision;
        if(revision.equals(loadedRevision))return;
        try{
            if(BrainFaceState.UNKNOWN.equals(brainState)||(rest&&imageRevision.isEmpty()))throw new IOException("No state image");
            File f=new File(getFilesDir(),rest?BrainFaceState.REST_FILE:"launcher-face.png");byte[] png=ReleaseStore.read(new AtomicFile(f).openRead(),256*1024);
            BitmapFactory.Options b=new BitmapFactory.Options();b.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(png,0,png.length,b);if(b.outWidth!=256||b.outHeight!=256)throw new IOException("Invalid face");
            Bitmap next=BitmapFactory.decodeByteArray(png,0,png.length);if(next==null)throw new IOException("Invalid bitmap");
            bubble.setImageBitmap(next);if(loadedBitmap!=null)loadedBitmap.recycle();loadedBitmap=next;loadedRevision=revision;
        }catch(Exception e){bubble.setImageBitmap(null);if(loadedBitmap!=null){loadedBitmap.recycle();loadedBitmap=null;}loadedRevision=revision;}
        bubble.setContentDescription(faces.getString("name","robot")+" · "+voiceStatus+" · "+FloatingVisionService.detail()+" · Toca para abrir o arrastra para mover");
    }
    private void detach(){
        if(added&&bubble!=null)try{wm.removeViewImmediate(bubble);}catch(RuntimeException ignored){}
        added=false;touching=false;dragging=false;if(bubble!=null)bubble.setImageBitmap(null);bubble=null;lp=null;loadedRevision=null;
        if(loadedBitmap!=null){loadedBitmap.recycle();loadedBitmap=null;}
    }
    @Override public void onConfigurationChanged(Configuration config){super.onConfigurationChanged(config);if(added){detach();sync();}}
    @Override public void onTaskRemoved(Intent rootIntent){body.overlay(false);disarmVoice("Micrófono apagado · aplicación cerrada");FloatingVisionService.stop(this);stopSelf();super.onTaskRemoved(rootIntent);}
    @Override public IBinder onBind(Intent i){return null;}
    @Override public void onDestroy(){
        if(body!=null)body.overlay(false);if(voice!=null)voice.close();handler.removeCallbacksAndMessages(null);detach();if(faces!=null)faces.unregisterOnSharedPreferenceChangeListener(faceChanges);
        if(receiverRegistered)try{unregisterReceiver(screen);}catch(IllegalArgumentException ignored){}
        if(instance==this)instance=null;stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();
    }
}
