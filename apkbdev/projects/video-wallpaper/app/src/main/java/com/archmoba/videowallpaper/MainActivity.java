package com.archmoba.videowallpaper;

import android.app.Activity;
import android.app.WallpaperManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.SurfaceTexture;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.FrameLayout;
import android.util.DisplayMetrics;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

public class MainActivity extends Activity {
    static final String ACTION_CHANGED="com.archmoba.videowallpaper.CHANGED", FILE_NAME="wallpaper.mp4";
    private static final int PICK_VIDEO=10;
    private TextureView preview;
    private VideoRenderer renderer;
    private TextView status;
    private Button choose,apply;
    private SeekBar zoom,x,y;
    private SharedPreferences prefs;
    private boolean resumed;
    private File video(){return new File(getFilesDir(),FILE_NAME);}
    private int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    private TextView text(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);return t;}
    @Override public void onCreate(Bundle state){
        super.onCreate(state); prefs=getSharedPreferences("framing",MODE_PRIVATE); getWindow().setStatusBarColor(0xff090e1d);getWindow().setNavigationBarColor(0xff090e1d);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(18),dp(8),dp(18),dp(8));root.setBackgroundColor(0xff090e1d);
        TextView title=text("ARCHMOBA · VIDEO FONDO",21,Color.WHITE);title.setGravity(Gravity.CENTER);root.addView(title);
        TextView sub=text("Ajusta tu video y conviértelo en fondo animado",12,0xffb0bfd2);sub.setGravity(Gravity.CENTER);root.addView(sub);
        preview=new TextureView(this); preview.setOpaque(true);
        FrameLayout frame=new FrameLayout(this); frame.setBackgroundColor(0xff121d30); LinearLayout.LayoutParams previewParams=new LinearLayout.LayoutParams(-1,0,1);previewParams.setMargins(0,dp(6),0,dp(3));root.addView(frame,previewParams);
        frame.addView(preview,new FrameLayout.LayoutParams(1,1,Gravity.CENTER));
        frame.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{ DisplayMetrics metrics=new DisplayMetrics(); getWindowManager().getDefaultDisplay().getRealMetrics(metrics); float ratio=(float)metrics.widthPixels/Math.max(1,metrics.heightPixels); int fw=r-l,fh=b-t; int pw=Math.min(fw,Math.round(fh*ratio)),ph=Math.min(fh,Math.round(fw/ratio)); if(pw>0 && ph>0 && (preview.getLayoutParams().width!=pw || preview.getLayoutParams().height!=ph)) { FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(pw,ph,Gravity.CENTER); preview.setLayoutParams(lp); } });
        status=text("Selecciona un video MP4",12,0xffc6d3e3);status.setGravity(Gravity.CENTER);root.addView(status);
        zoom=slider(root,"Zoom", "zoom",0,200);x=slider(root,"Izquierda / derecha", "x",50,100);y=slider(root,"Arriba / abajo", "y",50,100);
        LinearLayout buttons=new LinearLayout(this);buttons.setOrientation(LinearLayout.HORIZONTAL);
        Button reset=new Button(this);reset.setText("Centrar");buttons.addView(reset,new LinearLayout.LayoutParams(0,dp(48),1));
        choose=new Button(this);choose.setText("Elegir MP4");buttons.addView(choose,new LinearLayout.LayoutParams(0,dp(48),1));root.addView(buttons);
        apply=new Button(this);apply.setText("Aplicar fondo animado");root.addView(apply,new LinearLayout.LayoutParams(-1,dp(48)));
        TextView hint=text("Android permite inicio y, en equipos compatibles, bloqueo. Sin sonido.",11,0xff93a5bc);hint.setGravity(Gravity.CENTER);root.addView(hint);setContentView(root);
        preview.setSurfaceTextureListener(new TextureView.SurfaceTextureListener(){
            public void onSurfaceTextureAvailable(SurfaceTexture s,int w,int h){startPreview();}
            public void onSurfaceTextureSizeChanged(SurfaceTexture s,int w,int h){if(renderer!=null)renderer.resize(w,h);}
            public boolean onSurfaceTextureDestroyed(SurfaceTexture s){stopPreview();return true;}
            public void onSurfaceTextureUpdated(SurfaceTexture s){}
        });
        reset.setOnClickListener(v->{zoom.setProgress(0);x.setProgress(50);y.setProgress(50);});
        choose.setOnClickListener(v->{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("video/mp4");i.addCategory(Intent.CATEGORY_OPENABLE);try{startActivityForResult(i,PICK_VIDEO);}catch(Exception e){toast("No se encontró un selector de archivos.");}});
        apply.setOnClickListener(v->{if(!video().isFile()){toast("Selecciona un video primero.");return;}try{Intent i=new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER);i.putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,new ComponentName(this,VideoWallpaperService.class));startActivity(i);}catch(Exception e){try{startActivity(new Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER));}catch(Exception ex){toast("Tu dispositivo no abrió el selector de fondos animados.");}}});
        refresh();
    }
    private SeekBar slider(LinearLayout root,String label,String key,int fallback,int max){
        LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);row.setGravity(Gravity.CENTER_VERTICAL);
        TextView name=text(label,12,0xffd7e2ef);row.addView(name,new LinearLayout.LayoutParams(dp(135),dp(32)));
        SeekBar bar=new SeekBar(this);bar.setMax(max);bar.setProgress(prefs.getInt(key,fallback));row.addView(bar,new LinearLayout.LayoutParams(0,dp(32),1));root.addView(row);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar b,int value,boolean user){prefs.edit().putInt(key,value).apply();}public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}});return bar;
    }
    private void startPreview(){stopPreview();if(!resumed||!preview.isAvailable()||!video().isFile())return;renderer=new VideoRenderer(this,new Surface(preview.getSurfaceTexture()),preview.getWidth(),preview.getHeight(),true);renderer.start();}
    private void stopPreview(){if(renderer!=null){renderer.shutdown();renderer=null;}}
    private void refresh(){boolean exists=video().isFile();apply.setEnabled(exists);status.setText(exists?"Vista previa · video en bucle":"Selecciona un archivo MP4 de tu dispositivo");startPreview();}
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);if(request!=PICK_VIDEO||result!=RESULT_OK||data==null||data.getData()==null)return;
        Uri uri=data.getData();choose.setEnabled(false);apply.setEnabled(false);status.setText("Preparando video…");
        new Thread(()->{File tmp=new File(getFilesDir(),"wallpaper.tmp");boolean ok=false;
            try(InputStream in=getContentResolver().openInputStream(uri);FileOutputStream out=new FileOutputStream(tmp)){
                if(in==null)throw new Exception("archivo inaccesible");byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);out.getFD().sync();
                MediaMetadataRetriever m=new MediaMetadataRetriever();try{m.setDataSource(tmp.getAbsolutePath());if(!"yes".equals(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)))throw new Exception("sin video");}finally{m.release();}
                if(!tmp.renameTo(video()))throw new Exception("no se pudo guardar");ok=true;
            }catch(Exception e){tmp.delete();}
            final boolean done=ok;runOnUiThread(()->{choose.setEnabled(true);refresh();if(done){Intent changed=new Intent(ACTION_CHANGED);changed.setPackage(getPackageName());sendBroadcast(changed);}else toast("No se pudo abrir el video. Selecciona otro MP4 compatible.");});
        }).start();
    }
    @Override protected void onPause(){resumed=false;stopPreview();super.onPause();}
    @Override protected void onResume(){super.onResume();resumed=true;startPreview();}
    @Override protected void onDestroy(){stopPreview();super.onDestroy();}
}
