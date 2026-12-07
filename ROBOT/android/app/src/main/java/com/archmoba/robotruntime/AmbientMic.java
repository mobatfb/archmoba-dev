package com.archmoba.robotruntime;
import android.media.*;
import android.os.*;
import java.util.Arrays;
import java.util.List;
import android.util.Pair;

/** Audio samples are used only for RMS/attention, then zeroed. Worker serializes microphone release. */
final class AmbientMic {
    interface Listener{void sample(float level,boolean sound,boolean silenced,int side,float confidence,String method);void error(String why);}
    private final Listener listener;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final HandlerThread thread=new HandlerThread("robot-local-audition");
    private final Handler worker;
    private volatile int generation=0;
    private volatile boolean closed=false;
    private AudioRecord recorder;
    private int token=0;
    private final short[] pcm=new short[9600],single=new short[4800];
    private int channels=1,rate=16000,frontChannel=-1,rearChannel=-1;
    private double lagLimit=0,gainDifference=Double.NaN;
    private long nextMapping=0;
    private final SoundBearing.Stability bearing=new SoundBearing.Stability();
    private String method="sin geometría acústica";
    private final SoundAttention policy=new SoundAttention();
    private long lastData=0,lastReport=0;
    AmbientMic(Listener listener){this.listener=listener;thread.start();worker=new Handler(thread.getLooper());}
    void start(){if(closed)return;int ticket=++generation;worker.post(()->startWorker(ticket));}
    void stop(Runnable after){int ticket=++generation;worker.post(()->{release();if(after!=null)main.post(()->{if(!closed&&generation==ticket)after.run();});});}
    void close(){if(closed)return;closed=true;generation++;worker.post(()->{release();thread.quitSafely();});}
    private void startWorker(int ticket){
        release();if(closed||ticket!=generation)return;
        token=ticket;policy.reset();bearing.reset();lastData=SystemClock.elapsedRealtime();lastReport=0;nextMapping=0;
        try{
            if(!openRecord(48000,2,Build.VERSION.SDK_INT>=24?MediaRecorder.AudioSource.UNPROCESSED:MediaRecorder.AudioSource.VOICE_RECOGNITION)
                &&!openRecord(48000,2,MediaRecorder.AudioSource.VOICE_RECOGNITION)
                &&!openRecord(16000,1,MediaRecorder.AudioSource.VOICE_RECOGNITION))throw new IllegalStateException("Micrófono no disponible");
            worker.post(poll);
        }catch(RuntimeException e){error(ticket,"Micrófono no disponible");}
    }
    private boolean openRecord(int hz,int count,int source){
        try{
            int format=count==2?AudioFormat.CHANNEL_IN_STEREO:AudioFormat.CHANNEL_IN_MONO;
            int min=AudioRecord.getMinBufferSize(hz,format,AudioFormat.ENCODING_PCM_16BIT);
            if(min<=0)return false;
            recorder=new AudioRecord(source,hz,format,AudioFormat.ENCODING_PCM_16BIT,Math.max(min,hz*count/2));
            if(recorder.getState()!=AudioRecord.STATE_INITIALIZED)throw new IllegalStateException("No inicializado");
            recorder.startRecording();
            if(recorder.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IllegalStateException("No disponible");
            channels=recorder.getChannelCount();rate=recorder.getSampleRate();return true;
        }catch(RuntimeException e){release();return false;}
    }
    // Never infer front/rear from stereo labels alone. Require distinct direct built-in microphones.
    private void mapping(){
        int oldFront=frontChannel,oldRear=rearChannel;double oldLag=lagLimit,oldGain=gainDifference;
        frontChannel=rearChannel=-1;lagLimit=0;gainDifference=Double.NaN;method="dirección desconocida";
        if(channels!=2||Build.VERSION.SDK_INT<28){method="audio mono o API sin geometría";bearing.reset();return;}
        try{
            AudioDeviceInfo routed=recorder.getRoutedDevice();
            if(routed==null||routed.getType()!=AudioDeviceInfo.TYPE_BUILTIN_MIC){method="micrófono externo o ruta desconocida";bearing.reset();return;}
            List<MicrophoneInfo> active=recorder.getActiveMicrophones();
            MicrophoneInfo[] byChannel=new MicrophoneInfo[2];boolean[] invalid=new boolean[2];
            for(MicrophoneInfo mic:active)for(Pair<Integer,Integer> map:mic.getChannelMapping()){
                int ch=map.first;if(ch<0||ch>=2)continue;
                if(map.second!=MicrophoneInfo.CHANNEL_MAPPING_DIRECT||mic.getType()!=AudioDeviceInfo.TYPE_BUILTIN_MIC||byChannel[ch]!=null)invalid[ch]=true;
                else byChannel[ch]=mic;
            }
            if(invalid[0]||invalid[1]||byChannel[0]==null||byChannel[1]==null||byChannel[0]==byChannel[1]||byChannel[0].getDescription().equals(byChannel[1].getDescription())){bearing.reset();return;}
            MicrophoneInfo.Coordinate3F x=byChannel[0].getPosition(),y=byChannel[1].getPosition();
            if(known(x)&&known(y)){
                double dx=x.x-y.x,dy=x.y-y.y,dz=x.z-y.z,total=Math.sqrt(dx*dx+dy*dy+dz*dz);
                if(total>.006&&total<.3&&Math.abs(dz)/total>.85&&Math.abs(dz)*rate/343.0>=1.15){
                    frontChannel=dz>0?0:1;rearChannel=1-frontChannel;lagLimit=Math.min(32,total*rate/343.0);method="retardo entre micrófonos";
                }
            }
            MicrophoneInfo.Coordinate3F o=byChannel[0].getOrientation(),q=byChannel[1].getOrientation();
            if(known(o)&&known(q)&&Math.abs(o.z)>.8&&Math.abs(q.z)>.8&&o.z*q.z<0&&byChannel[0].getDirectionality()==MicrophoneInfo.DIRECTIONALITY_CARDIOID&&byChannel[1].getDirectionality()==MicrophoneInfo.DIRECTIONALITY_CARDIOID){
                int front=o.z>0?0:1;float sa=byChannel[front].getSensitivity(),sb=byChannel[1-front].getSensitivity();
                if(Float.isFinite(sa)&&Float.isFinite(sb)&&sa!=MicrophoneInfo.SENSITIVITY_UNKNOWN&&sb!=MicrophoneInfo.SENSITIVITY_UNKNOWN&&Math.abs(sa-sb)<20&&(frontChannel==-1||frontChannel==front)){
                    frontChannel=front;rearChannel=1-front;gainDifference=sa-sb;method=lagLimit>0?"retardo y energía direccional":"energía de micrófonos direccionales";
                }
            }
        }catch(Exception ignored){frontChannel=rearChannel=-1;lagLimit=0;gainDifference=Double.NaN;method="geometría no disponible";}
        if(oldFront!=frontChannel||oldRear!=rearChannel||oldLag!=lagLimit||Double.compare(oldGain,gainDifference)!=0)bearing.reset();
    }
    private static boolean known(MicrophoneInfo.Coordinate3F p){return p!=null&&Float.isFinite(p.x)&&Float.isFinite(p.y)&&Float.isFinite(p.z)&&Math.abs(p.x)<10&&Math.abs(p.y)<10&&Math.abs(p.z)<10;}
    private final Runnable poll=new Runnable(){@Override public void run(){
        final int ticket=token;
        if(closed||ticket!=generation||recorder==null){release();return;}
        try{
            int n=recorder.read(pcm,0,Math.min(pcm.length,Math.max(channels,rate*channels/10)),AudioRecord.READ_NON_BLOCKING);
            long now=SystemClock.elapsedRealtime();
            if(n<0){error(ticket,"Micrófono ocupado o desconectado");return;}
            if(n>0){
                lastData=now;
                boolean muted=false;
                if(Build.VERSION.SDK_INT>=29){
                    AudioRecordingConfiguration config=recorder.getActiveRecordingConfiguration();muted=config!=null&&config.isClientSilenced();
                }
                if(now>=nextMapping){mapping();nextMapping=now+1500;}
                int frames=Math.min(single.length,n/Math.max(1,channels));
                if(frames==0){worker.postDelayed(this,30);return;}
                // Avoid cancellation of acoustic activity by opposite channel phase.
                int strongest=0;if(channels==2){long s0=0,s1=0;for(int k=0;k<frames;k++){long u=pcm[2*k],v=pcm[2*k+1];s0+=u*u;s1+=v*v;}strongest=s1>s0?1:0;}
                for(int k=0;k<frames;k++)single[k]=pcm[k*channels+strongest];
                if(!muted)SignalBuffers.audio(single,frames,rate);else SignalBuffers.clearAudio();
                SoundAttention.Result result=policy.observe(single,frames);
                SoundBearing.Result estimate=SoundBearing.Result.UNKNOWN;
                if(!muted&&result.level>.09f&&frontChannel>=0&&channels==2)
                    estimate=bearing.accept(SoundBearing.estimate(pcm,frames,frontChannel,lagLimit,gainDifference));
                else bearing.reset();
                Arrays.fill(pcm,(short)0);Arrays.fill(single,(short)0);
                if(now-lastReport>=150||result.trigger){
                    lastReport=now;final boolean silence=muted;final float value=muted?0:result.level;final boolean sound=!muted&&result.trigger;
                    final SoundBearing.Result direction=estimate;final String kind=method;
                    main.post(()->{if(!closed&&ticket==generation)listener.sample(value,sound,silence,direction.side,direction.confidence,kind);});
                }
            }else if(now-lastData>3000){error(ticket,"Sin muestras de micrófono");return;}
            worker.postDelayed(this,50);
        }catch(RuntimeException e){error(ticket,"Captura de audio interrumpida");}
    }};
    private void error(int ticket,String why){release();main.post(()->{if(!closed&&ticket==generation)listener.error(why);});}
    private void release(){
        SignalBuffers.clearAudio();
        worker.removeCallbacks(poll);Arrays.fill(pcm,(short)0);Arrays.fill(single,(short)0);bearing.reset();
        if(recorder!=null){try{recorder.stop();}catch(RuntimeException ignored){}try{recorder.release();}catch(RuntimeException ignored){}recorder=null;}
    }
}
