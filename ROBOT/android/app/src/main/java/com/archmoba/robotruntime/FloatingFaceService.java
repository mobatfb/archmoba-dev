package com.archmoba.robotruntime;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.util.AtomicFile;
import android.view.*;
import android.widget.ImageView;
import java.io.*;

/** Persistent user-authorized companion bubble. It only displays the latest generated
 * face from private storage; there is no WebView, recording, or sensor access here. */
public final class FloatingFaceService extends Service {
    static final String PREFS="floating-face", ENABLED="enabled", ASKED="asked";
    static final String STOP="com.archmoba.robotruntime.FLOAT_STOP";
    static final String OPEN="com.archmoba.robotruntime.FLOAT_OPEN";
    private static final String CHANNEL="robot-floating-face";
    private static final int NOTIFICATION=1301;
    private static FloatingFaceService instance;
    private static boolean hostVisible=false;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private WindowManager wm; private Context windowContext;
    private ImageView bubble; private WindowManager.LayoutParams lp;
    private SharedPreferences prefs,faces;
    private boolean added=false,dragging=false,receiverRegistered=false;
    private float xFraction=.94f,yFraction=.42f;
    private float downX,downY;
    private int startX,startY,slop,size,maxX,maxY;
    private String loadedRevision=null;
    private Bitmap loadedBitmap;
    private final Runnable check=new Runnable(){@Override public void run(){sync();if(instance==FloatingFaceService.this)handler.postDelayed(this,3000);}};
    private final BroadcastReceiver screen=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent i){if(Intent.ACTION_SCREEN_OFF.equals(i.getAction()))detach();else sync();}};
    private final SharedPreferences.OnSharedPreferenceChangeListener faceChanges=(p,k)->{if("faceRevision".equals(k)||"name".equals(k)){handler.post(()->{if(instance==this){refreshFace();}});}};
    static SharedPreferences settings(Context c){return c.getSharedPreferences(PREFS,Context.MODE_PRIVATE);}
    static boolean enabled(Context c){return settings(c).getBoolean(ENABLED,false);}
    static boolean startIfAllowed(Context c){
        if(!enabled(c)||!Settings.canDrawOverlays(c))return false;
        try{c.startForegroundService(new Intent(c,FloatingFaceService.class));return true;}
        catch(RuntimeException e){return false;}
    }
    static void disable(Context c){settings(c).edit().putBoolean(ENABLED,false).apply();c.stopService(new Intent(c,FloatingFaceService.class));}
    static void hostVisible(boolean visible){hostVisible=visible;if(instance!=null)instance.sync();}
    static Intent openIntent(Context c){return new Intent(c,MainActivity.class).setAction(OPEN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);}
    private int dp(float n){return Math.round(n*windowContext.getResources().getDisplayMetrics().density);}
    @Override public void onCreate(){
        super.onCreate();instance=this;prefs=settings(this);faces=getSharedPreferences("launcher-face",MODE_PRIVATE);
        xFraction=prefs.getFloat("x",.94f);yFraction=prefs.getFloat("y",.42f);
        windowContext=this;
        if(Build.VERSION.SDK_INT>=30){try{android.view.Display d=getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);if(d!=null)windowContext=createDisplayContext(d).createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,null);}catch(RuntimeException ignored){}}
        wm=(WindowManager)windowContext.getSystemService(WINDOW_SERVICE);size=dp(76);slop=ViewConfiguration.get(windowContext).getScaledTouchSlop();
        faces.registerOnSharedPreferenceChangeListener(faceChanges);
        IntentFilter filter=new IntentFilter();filter.addAction(Intent.ACTION_SCREEN_ON);filter.addAction(Intent.ACTION_SCREEN_OFF);filter.addAction(Intent.ACTION_USER_PRESENT);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(screen,filter,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(screen,filter);receiverRegistered=true;
    }
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i!=null&&STOP.equals(i.getAction())){prefs.edit().putBoolean(ENABLED,false).apply();detach();stopSelf();return START_NOT_STICKY;}
        if(!enabled(this)||!Settings.canDrawOverlays(this)){stopSelf();return START_NOT_STICKY;}
        try{
            NotificationManager nm=getSystemService(NotificationManager.class);
            NotificationChannel channel=new NotificationChannel(CHANNEL,"Rostro flotante",NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Mantiene visible el rostro del robot; no captura audio ni video.");nm.createNotificationChannel(channel);
            PendingIntent open=PendingIntent.getActivity(this,11,openIntent(this),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            PendingIntent stop=PendingIntent.getService(this,12,new Intent(this,FloatingFaceService.class).setAction(STOP),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder builder=new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.robot_launcher).setContentTitle("ROBOT · Rostro flotante").setContentText("Toca el rostro para abrirlo. Arrastra para moverlo.").setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).addAction(new Notification.Action.Builder(null,"Desactivar",stop).build());
            if(Build.VERSION.SDK_INT>=31)builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
            if(Build.VERSION.SDK_INT>=34)startForeground(NOTIFICATION,builder.build(),ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);else startForeground(NOTIFICATION,builder.build());
            sync();handler.removeCallbacks(check);handler.postDelayed(check,3000);return START_STICKY;
        }catch(RuntimeException e){stopSelf();return START_NOT_STICKY;}
    }
    private boolean unlocked(){PowerManager p=getSystemService(PowerManager.class);KeyguardManager k=getSystemService(KeyguardManager.class);return p!=null&&p.isInteractive()&&(k==null||!k.isKeyguardLocked());}
    private void sync(){
        if(instance!=this)return;
        if(!enabled(this)||!Settings.canDrawOverlays(this)){detach();stopSelf();return;}
        if(hostVisible||!unlocked()){detach();return;}
        if(!added)attach();
        else if(!dragging){bounds();lp.x=FloatingPosition.pixel(xFraction,maxX);lp.y=FloatingPosition.pixel(yFraction,maxY);updateWindow();}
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
            bubble=new ImageView(windowContext);bubble.setScaleType(ImageView.ScaleType.FIT_CENTER);
            GradientDrawable bg=new GradientDrawable();bg.setColor(0xff040910);bg.setCornerRadius(dp(19));bg.setStroke(dp(1),0xff65e7ff);
            bubble.setBackground(bg);bubble.setClipToOutline(true);bubble.setElevation(dp(5));bubble.setPadding(dp(2),dp(2),dp(2),dp(2));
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
                downX=event.getRawX();downY=event.getRawY();startX=lp.x;startY=lp.y;dragging=false;return true;
            case MotionEvent.ACTION_MOVE:{
                float dx=event.getRawX()-downX,dy=event.getRawY()-downY;
                if(dragging||FloatingPosition.moved(dx,dy,slop)){dragging=true;lp.x=FloatingPosition.clamp(startX+Math.round(dx),0,maxX);lp.y=FloatingPosition.clamp(startY+Math.round(dy),0,maxY);updateWindow();}
                return true;
            }
            case MotionEvent.ACTION_UP:
                if(dragging)savePosition();else v.performClick();dragging=false;return true;
            case MotionEvent.ACTION_CANCEL:
                if(dragging)savePosition();dragging=false;return true;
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
        String revision=faces.getString("faceRevision",faces.getString("applied",""));
        if(revision.equals(loadedRevision))return;
        try{
            File f=new File(getFilesDir(),"launcher-face.png");byte[] png=ReleaseStore.read(new AtomicFile(f).openRead(),256*1024);
            BitmapFactory.Options b=new BitmapFactory.Options();b.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(png,0,png.length,b);if(b.outWidth!=256||b.outHeight!=256)throw new IOException("Invalid face");
            Bitmap next=BitmapFactory.decodeByteArray(png,0,png.length);if(next==null)throw new IOException("Invalid bitmap");
            bubble.setImageBitmap(next);if(loadedBitmap!=null)loadedBitmap.recycle();loadedBitmap=next;loadedRevision=revision;
        }catch(Exception e){bubble.setImageResource(R.drawable.robot_launcher);loadedRevision=null;}
        bubble.setContentDescription("Abrir "+faces.getString("name","robot"));
    }
    private void detach(){
        if(added&&bubble!=null)try{wm.removeViewImmediate(bubble);}catch(RuntimeException ignored){}
        added=false;dragging=false;if(bubble!=null)bubble.setImageDrawable(null);bubble=null;lp=null;loadedRevision=null;
        if(loadedBitmap!=null){loadedBitmap.recycle();loadedBitmap=null;}
    }
    @Override public void onConfigurationChanged(Configuration config){super.onConfigurationChanged(config);if(added){detach();sync();}}
    @Override public IBinder onBind(Intent i){return null;}
    @Override public void onDestroy(){
        handler.removeCallbacksAndMessages(null);detach();if(faces!=null)faces.unregisterOnSharedPreferenceChangeListener(faceChanges);
        if(receiverRegistered)try{unregisterReceiver(screen);}catch(IllegalArgumentException ignored){}
        if(instance==this)instance=null;stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();
    }
}
