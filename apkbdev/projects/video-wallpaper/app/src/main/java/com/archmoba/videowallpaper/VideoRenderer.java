package com.archmoba.videowallpaper;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.SurfaceTexture;
import android.media.MediaPlayer;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.view.Surface;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/** One renderer per wallpaper/preview surface, with identical crop calculations. */
final class VideoRenderer extends Thread {
    private final Context context;
    private final Surface output;
    private final boolean ownsOutput;
    private volatile boolean running = true, visible = true;
    private volatile int width, height;
    private final SharedPreferences prefs;
    private MediaPlayer player;
    private SurfaceTexture texture;
    private Surface input;
    private EGLDisplay display;
    private EGLContext eglContext;
    private EGLSurface eglSurface;
    private int program, textureId;
    private volatile boolean frame;
    private int vw = 1, vh = 1;
    private final float[] matrix = new float[16];
    private final FloatBuffer vertices = buffer(new float[]{-1,-1, 1,-1, -1,1, 1,1});
    private final FloatBuffer uv = buffer(new float[8]);
    VideoRenderer(Context context, Surface output, int width, int height, boolean ownsOutput) {
        this.context=context.getApplicationContext(); this.output=output; this.width=width; this.height=height; this.ownsOutput=ownsOutput;
        prefs=context.getSharedPreferences("framing", Context.MODE_PRIVATE);
    }
    private static FloatBuffer buffer(float[] values) { FloatBuffer b=ByteBuffer.allocateDirect(values.length*4).order(ByteOrder.nativeOrder()).asFloatBuffer(); b.put(values).position(0); return b; }
    void resize(int w,int h) { width=w; height=h; }
    void setVisible(boolean value) { visible=value; }
    void shutdown() { running=false; interrupt(); }
    private static int shader(int type,String source) {
        int s=GLES20.glCreateShader(type); GLES20.glShaderSource(s,source); GLES20.glCompileShader(s);
        int[] ok=new int[1]; GLES20.glGetShaderiv(s,GLES20.GL_COMPILE_STATUS,ok,0);
        if(ok[0]==0) throw new IllegalStateException(GLES20.glGetShaderInfoLog(s)); return s;
    }
    private void init() throws Exception {
        display=EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY); int[] ver=new int[2];
        if(!EGL14.eglInitialize(display,ver,0,ver,1)) throw new IllegalStateException("EGL init");
        int[] attrs={EGL14.EGL_RENDERABLE_TYPE,4,EGL14.EGL_SURFACE_TYPE,EGL14.EGL_WINDOW_BIT,EGL14.EGL_RED_SIZE,8,EGL14.EGL_GREEN_SIZE,8,EGL14.EGL_BLUE_SIZE,8,EGL14.EGL_NONE};
        EGLConfig[] configs=new EGLConfig[1]; int[] count=new int[1];
        if(!EGL14.eglChooseConfig(display,attrs,0,configs,0,1,count,0)||count[0]==0) throw new IllegalStateException("EGL config");
        eglContext=EGL14.eglCreateContext(display,configs[0],EGL14.EGL_NO_CONTEXT,new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION,2,EGL14.EGL_NONE},0);
        eglSurface=EGL14.eglCreateWindowSurface(display,configs[0],output,new int[]{EGL14.EGL_NONE},0);
        if(!EGL14.eglMakeCurrent(display,eglSurface,eglSurface,eglContext)) throw new IllegalStateException("EGL surface");
        String vs="attribute vec4 position; attribute vec2 texcoord; uniform mat4 texMatrix; varying vec2 uv; void main(){gl_Position=position; uv=(texMatrix*vec4(texcoord,0.0,1.0)).xy;}";
        String fs="#extension GL_OES_EGL_image_external : require\nprecision mediump float; varying vec2 uv; uniform samplerExternalOES video; void main(){gl_FragColor=texture2D(video,uv);}";
        program=GLES20.glCreateProgram(); GLES20.glAttachShader(program,shader(GLES20.GL_VERTEX_SHADER,vs)); GLES20.glAttachShader(program,shader(GLES20.GL_FRAGMENT_SHADER,fs)); GLES20.glLinkProgram(program);
        int[] linked=new int[1]; GLES20.glGetProgramiv(program,GLES20.GL_LINK_STATUS,linked,0); if(linked[0]==0) throw new IllegalStateException("shader link");
        int[] ids=new int[1]; GLES20.glGenTextures(1,ids,0); textureId=ids[0]; GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,textureId);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_LINEAR); GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_WRAP_S,GLES20.GL_CLAMP_TO_EDGE); GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_WRAP_T,GLES20.GL_CLAMP_TO_EDGE);
        texture=new SurfaceTexture(textureId); texture.setOnFrameAvailableListener(t -> frame=true); input=new Surface(texture);
        player=new MediaPlayer(); player.setSurface(input); player.setDataSource(new File(context.getFilesDir(),MainActivity.FILE_NAME).getAbsolutePath()); player.setLooping(true); player.setVolume(0,0); player.prepare(); vw=Math.max(1,player.getVideoWidth()); vh=Math.max(1,player.getVideoHeight());
    }
    private void draw() {
        if(frame) { frame=false; texture.updateTexImage(); texture.getTransformMatrix(matrix); }
        float aspect=(float)Math.max(1,width)/Math.max(1,height), video=(float)vw/vh;
        float zoom=Math.max(1f,prefs.getInt("zoom",0)/100f+1f);
        float cropX=Math.min(1f,aspect/video)/zoom, cropY=Math.min(1f,video/aspect)/zoom;
        float x=(prefs.getInt("x",50)-50)/50f, y=(prefs.getInt("y",50)-50)/50f;
        float left=(1-cropX)*(1-x)/2, bottom=(1-cropY)*(1+y)/2;
        uv.position(0); uv.put(new float[]{left,bottom,left+cropX,bottom,left,bottom+cropY,left+cropX,bottom+cropY}).position(0);
        GLES20.glViewport(0,0,Math.max(1,width),Math.max(1,height)); GLES20.glClearColor(0,0,0,1); GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT); GLES20.glUseProgram(program);
        int pos=GLES20.glGetAttribLocation(program,"position"), tex=GLES20.glGetAttribLocation(program,"texcoord");
        GLES20.glEnableVertexAttribArray(pos); GLES20.glVertexAttribPointer(pos,2,GLES20.GL_FLOAT,false,0,vertices);
        GLES20.glEnableVertexAttribArray(tex); GLES20.glVertexAttribPointer(tex,2,GLES20.GL_FLOAT,false,0,uv);
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(program,"texMatrix"),1,false,matrix,0);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0); GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,textureId); GLES20.glUniform1i(GLES20.glGetUniformLocation(program,"video"),0);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP,0,4); EGL14.eglSwapBuffers(display,eglSurface);
    }
    @Override public void run() {
        try {
            init(); boolean playing=false;
            while(running) {
                if(visible && !playing) { player.start(); playing=true; }
                if(!visible && playing) { player.pause(); playing=false; }
                if(visible && (frame || matrix[15]!=0)) draw();
                try { Thread.sleep(33); } catch(InterruptedException ignored) {}
            }
        } catch(Exception e) { android.util.Log.e("VideoFondo","Error al reproducir el video",e); }
        finally {
            if(player!=null) { player.reset(); player.release(); }
            if(input!=null) input.release(); if(texture!=null) texture.release();
            if(display!=null && display!=EGL14.EGL_NO_DISPLAY) { EGL14.eglMakeCurrent(display,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_CONTEXT); if(eglSurface!=null) EGL14.eglDestroySurface(display,eglSurface); if(eglContext!=null) EGL14.eglDestroyContext(display,eglContext); EGL14.eglReleaseThread(); EGL14.eglTerminate(display); }
            if(ownsOutput) output.release();
        }
    }
}
