package com.archmoba.robotruntime;
import android.media.Image;
import android.os.SystemClock;
import org.json.*;
import java.nio.*;
import java.util.*;

/** Ephemeral, downsampled sensor buffers. Never writes recordings or frames. */
final class SignalBuffers {
    static final int SIDE=128;
    private static final double[] HZ={125,250,500,1000,2000,3000,4000,6000};
    private static volatile float[] rgb,pcm,features;
    private static volatile long imageAt,audioAt;
    private static volatile int sampleRate;
    private static long lastAudio;
    static void image(Image image){
        try{
            Image.Plane[] p=image.getPlanes();if(p.length<3)return;ByteBuffer[] b={p[0].getBuffer(),p[1].getBuffer(),p[2].getBuffer()};
            float[] v=new float[SIDE*SIDE*3];int width=image.getWidth(),height=image.getHeight();int n=SIDE*SIDE;
            for(int y=0;y<SIDE;y++)for(int x=0;x<SIDE;x++){
                int sx=(2*x+1)*width/(2*SIDE),sy=(2*y+1)*height/(2*SIDE),k=y*SIDE+x;
                int l=sample(p[0],b[0],sx,sy),u=sample(p[1],b[1],sx/2,sy/2)-128,w=sample(p[2],b[2],sx/2,sy/2)-128;
                v[k]=clamp((l+1.402*w)/255);v[k+n]=clamp((l-.344136*u-.714136*w)/255);v[k+n*2]=clamp((l+1.772*u)/255);
            }
            rgb=v;imageAt=SystemClock.elapsedRealtime();
        }catch(RuntimeException ignored){}
    }
    private static int sample(Image.Plane p,ByteBuffer b,int x,int y){int at=b.position()+y*p.getRowStride()+x*p.getPixelStride();if(at<0||at>=b.limit())throw new IllegalArgumentException("YUV");return b.get(at)&255;}
    private static float clamp(double v){return (float)Math.max(0,Math.min(1,v));}
    static synchronized void audio(short[] data,int length,int rate){
        long now=SystemClock.elapsedRealtime();if(now-lastAudio<350||length<16||rate<=0)return;lastAudio=now;
        int count=Math.min(2048,length);float[] samples=new float[count];double sum=0,peak=0;int crossings=0;
        for(int i=0;i<count;i++){float v=data[i]/32768f;samples[i]=v;sum+=v*v;peak=Math.max(peak,Math.abs(v));if(i>0&&Math.signum(v)!=Math.signum(samples[i-1]))crossings++;}
        float[] f=new float[11];f[0]=(float)Math.sqrt(sum/count);f[1]=(float)peak;f[2]=(float)crossings/count;double[] hz=HZ;
        for(int k=0;k<hz.length;k++){if(hz[k]>=rate/2.0)continue;double coef=2*Math.cos(2*Math.PI*hz[k]/rate),s1=0,s2=0;for(float x:samples){double s=x+coef*s1-s2;s2=s1;s1=s;}f[k+3]=(float)Math.sqrt(Math.max(0,s1*s1+s2*s2-coef*s1*s2))/count;}
        pcm=samples;features=f;sampleRate=rate;audioAt=now;
    }
    static void clearImage(){rgb=null;imageAt=0;}
    static synchronized void clearAudio(){pcm=null;features=null;audioAt=0;}
    static float[] visual(){return visual(SIDE,SIDE,false);}
    static float[] visual(int width,int height,boolean nhwc){
        float[] a=rgb;if(a==null||!RuntimeBudget.recent(SystemClock.elapsedRealtime(),imageAt,2500)||width<8||height<8||width>256||height>256)return null;
        int plane=width*height,src=SIDE*SIDE;float[] result=new float[plane*3];
        for(int y=0;y<height;y++)for(int x=0;x<width;x++){int k=y*width+x,j=Math.min(SIDE-1,y*SIDE/height)*SIDE+Math.min(SIDE-1,x*SIDE/width);for(int c=0;c<3;c++)result[nhwc?3*k+c:c*plane+k]=a[c*src+j];}return result;
    }
    static float[] sound(){return sound(2048);}
    static float[] sound(int count){float[] a=pcm;if(a==null||!RuntimeBudget.recent(SystemClock.elapsedRealtime(),audioAt,1500)||count<16||count>2048)return null;return Arrays.copyOf(a,count);}
    static float[] spectrum(){float[] a=features;return a!=null&&RuntimeBudget.recent(SystemClock.elapsedRealtime(),audioAt,1500)?a.clone():null;}
    static JSONObject status(){JSONObject j=new JSONObject();try{j.put("imageReady",rgb!=null&&RuntimeBudget.recent(SystemClock.elapsedRealtime(),imageAt,2500));j.put("imageSide",SIDE);j.put("audioReady",features!=null&&RuntimeBudget.recent(SystemClock.elapsedRealtime(),audioAt,1500));j.put("sampleRate",sampleRate);float[] spectrum=spectrum();if(spectrum!=null){JSONArray values=new JSONArray();for(float value:spectrum)values.put((double)value);j.put("spectrum",values);}}catch(Exception ignored){}return j;}
}
