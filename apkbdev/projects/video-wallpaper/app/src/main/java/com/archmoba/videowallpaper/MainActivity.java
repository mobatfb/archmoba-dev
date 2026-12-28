package com.archmoba.videowallpaper;

import android.app.Activity;
import android.app.WallpaperManager;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Color;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

public class MainActivity extends Activity {
    static final String ACTION_CHANGED = "com.archmoba.videowallpaper.CHANGED";
    static final String FILE_NAME = "wallpaper.mp4";
    private static final int PICK_VIDEO = 10;
    private VideoView preview;
    private TextView status;
    private Button choose, apply;
    private File video() { return new File(getFilesDir(), FILE_NAME); }
    private int dp(int n) { return (int)(n * getResources().getDisplayMetrics().density + .5f); }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.rgb(9, 14, 29));
        getWindow().setNavigationBarColor(Color.rgb(9, 14, 29));
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(24), dp(20), dp(24), dp(16)); root.setBackgroundColor(Color.rgb(9, 14, 29));
        TextView title = new TextView(this); title.setText("VIDEO FONDO"); title.setTextSize(27); title.setTextColor(Color.WHITE); title.setGravity(Gravity.CENTER); root.addView(title);
        TextView subtitle = new TextView(this); subtitle.setText("Tu video favorito, siempre en movimiento"); subtitle.setTextSize(14); subtitle.setTextColor(0xffb0bfd2); subtitle.setGravity(Gravity.CENTER); subtitle.setPadding(0,dp(5),0,dp(14)); root.addView(subtitle);
        preview = new VideoView(this); preview.setBackgroundColor(Color.BLACK); root.addView(preview, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        status = new TextView(this); status.setTextColor(0xffc6d3e3); status.setGravity(Gravity.CENTER); status.setPadding(0,dp(10),0,dp(8)); root.addView(status);
        choose = new Button(this); choose.setText("Seleccionar video MP4"); root.addView(choose, new LinearLayout.LayoutParams(-1,dp(52)));
        apply = new Button(this); apply.setText("Aplicar fondo animado"); root.addView(apply, new LinearLayout.LayoutParams(-1,dp(52)));
        TextView hint = new TextView(this); hint.setText("En la vista de Android, elige inicio o inicio y bloqueo si tu teléfono lo permite. El fondo se reproduce sin sonido."); hint.setTextColor(0xff93a5bc); hint.setTextSize(12); hint.setGravity(Gravity.CENTER); hint.setPadding(0,dp(8),0,0); root.addView(hint);
        setContentView(root);
        choose.setOnClickListener(v -> { Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT); intent.setType("video/mp4"); intent.addCategory(Intent.CATEGORY_OPENABLE); try { startActivityForResult(intent, PICK_VIDEO); } catch (Exception e) { toast("No se encontró un selector de archivos."); } });
        apply.setOnClickListener(v -> { if (!video().isFile()) { toast("Selecciona un video primero."); return; } try { Intent i = new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER); i.putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, new ComponentName(this, VideoWallpaperService.class)); startActivity(i); } catch (Exception e) { try { startActivity(new Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)); } catch (Exception ex) { toast("Tu dispositivo no abrió el selector de fondos animados."); } } });
        refresh();
    }
    private void toast(String s) { Toast.makeText(this,s,Toast.LENGTH_LONG).show(); }
    private void refresh() {
        boolean exists = video().isFile(); apply.setEnabled(exists); status.setText(exists ? "Video listo · reproducción en bucle" : "Selecciona un archivo MP4 de tu dispositivo");
        if (exists) { preview.setVideoPath(video().getAbsolutePath()); preview.setOnPreparedListener(p -> { p.setLooping(true); p.setVolume(0,0); preview.setBackgroundColor(Color.TRANSPARENT); p.start(); }); preview.setOnErrorListener((p,w,e) -> { status.setText("No se pudo reproducir este video. Prueba otro MP4."); return true; }); }
    }
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request,result,data);
        if (request != PICK_VIDEO || result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData(); choose.setEnabled(false); apply.setEnabled(false); status.setText("Preparando video…");
        new Thread(() -> {
            File tmp = new File(getFilesDir(), "wallpaper.tmp"); boolean ok = false;
            try (InputStream in = getContentResolver().openInputStream(uri); FileOutputStream out = new FileOutputStream(tmp)) {
                if (in == null) throw new Exception("archivo inaccesible"); byte[] buffer = new byte[65536]; int n; while ((n=in.read(buffer)) != -1) out.write(buffer,0,n); out.getFD().sync();
                MediaMetadataRetriever retriever = new MediaMetadataRetriever();
                try { retriever.setDataSource(tmp.getAbsolutePath()); if (!"yes".equals(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO))) throw new Exception("sin video"); } finally { retriever.release(); }
                if (!tmp.renameTo(video())) throw new Exception("no se pudo guardar"); ok = true;
            } catch (Exception ignored) { tmp.delete(); }
            final boolean done=ok;
            runOnUiThread(() -> { choose.setEnabled(true); refresh(); if (done) { Intent changed = new Intent(ACTION_CHANGED); changed.setPackage(getPackageName()); sendBroadcast(changed); } else toast("No se pudo abrir el video. Selecciona otro MP4 compatible."); });
        }).start();
    }
    @Override protected void onPause() { super.onPause(); preview.pause(); }
    @Override protected void onResume() { super.onResume(); if (video().isFile()) preview.start(); }
    @Override protected void onDestroy() { preview.stopPlayback(); super.onDestroy(); }
}
