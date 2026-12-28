package com.archmoba.videowallpaper;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.MediaPlayer;
import android.os.Build;
import android.service.wallpaper.WallpaperService;
import android.view.SurfaceHolder;
import java.io.File;

public class VideoWallpaperService extends WallpaperService {
    @Override public Engine onCreateEngine() { return new VideoEngine(); }
    private final class VideoEngine extends Engine {
        private MediaPlayer player;
        private boolean visible, surfaceReady, prepared;
        private final BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) { if (surfaceReady) load(); }
        };
        @Override public void onCreate(SurfaceHolder holder) {
            super.onCreate(holder);
            IntentFilter filter = new IntentFilter(MainActivity.ACTION_CHANGED);
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(receiver, filter);
        }
        @Override public void onSurfaceCreated(SurfaceHolder holder) { super.onSurfaceCreated(holder); surfaceReady = true; load(); }
        private void load() {
            release(); File file = new File(getFilesDir(), MainActivity.FILE_NAME);
            if (!surfaceReady || !file.isFile()) return;
            try {
                MediaPlayer next = new MediaPlayer(); player = next;
                next.setSurface(getSurfaceHolder().getSurface()); next.setDataSource(file.getAbsolutePath());
                next.setLooping(true); next.setVolume(0f,0f);
                next.setOnPreparedListener(p -> { if (p != player) return; prepared = true; try { p.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING); if (visible) p.start(); } catch (IllegalStateException ignored) {} });
                next.setOnErrorListener((p, what, extra) -> { if (p == player) release(); return true; });
                next.prepareAsync();
            } catch (Exception e) { release(); }
        }
        @Override public void onVisibilityChanged(boolean value) {
            super.onVisibilityChanged(value); visible = value;
            if (player == null && value && surfaceReady) load();
            else if (player != null && prepared) try { if (value) player.start(); else player.pause(); } catch (IllegalStateException ignored) {}
        }
        @Override public void onSurfaceDestroyed(SurfaceHolder holder) { surfaceReady = false; release(); super.onSurfaceDestroyed(holder); }
        private void release() { prepared = false; MediaPlayer old = player; player = null; if (old != null) { old.reset(); old.release(); } }
        @Override public void onDestroy() { unregisterReceiver(receiver); release(); super.onDestroy(); }
    }
}
