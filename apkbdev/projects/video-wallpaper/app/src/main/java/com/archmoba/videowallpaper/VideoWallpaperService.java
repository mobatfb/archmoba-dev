package com.archmoba.videowallpaper;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Rect;
import android.os.Build;
import android.service.wallpaper.WallpaperService;
import android.view.SurfaceHolder;

public class VideoWallpaperService extends WallpaperService {
    @Override public Engine onCreateEngine() { return new VideoEngine(); }
    private final class VideoEngine extends Engine {
        private VideoRenderer renderer;
        private boolean visible, ready;
        private final BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) { if (ready) startRenderer(); }
        };
        @Override public void onCreate(SurfaceHolder holder) {
            super.onCreate(holder); IntentFilter f=new IntentFilter(MainActivity.ACTION_CHANGED);
            if(Build.VERSION.SDK_INT>=33) registerReceiver(receiver,f,Context.RECEIVER_NOT_EXPORTED); else registerReceiver(receiver,f);
        }
        private void stopRenderer() { if(renderer!=null) { renderer.shutdown(); renderer=null; } }
        private void startRenderer() {
            stopRenderer(); if(!ready) return;
            Rect r=getSurfaceHolder().getSurfaceFrame(); renderer=new VideoRenderer(VideoWallpaperService.this,getSurfaceHolder().getSurface(),r.width(),r.height(),false); renderer.setVisible(visible); renderer.start();
        }
        @Override public void onSurfaceCreated(SurfaceHolder h) { super.onSurfaceCreated(h); ready=true; startRenderer(); }
        @Override public void onSurfaceChanged(SurfaceHolder h,int format,int width,int height) { super.onSurfaceChanged(h,format,width,height); if(renderer!=null) renderer.resize(width,height); }
        @Override public void onVisibilityChanged(boolean value) { super.onVisibilityChanged(value); visible=value; if(renderer!=null) renderer.setVisible(value); }
        @Override public void onSurfaceDestroyed(SurfaceHolder h) { ready=false; stopRenderer(); super.onSurfaceDestroyed(h); }
        @Override public void onDestroy() { unregisterReceiver(receiver); stopRenderer(); super.onDestroy(); }
    }
}
