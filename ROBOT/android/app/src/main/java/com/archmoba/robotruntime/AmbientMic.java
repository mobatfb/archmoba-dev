package com.archmoba.robotruntime;
import android.media.*;
import android.os.*;
import java.util.Arrays;

/** Audio samples are used only for RMS/attention, then zeroed. Worker serializes microphone release. */
final class AmbientMic {
    interface Listener{void sample(float level,boolean sound,boolean silenced);void error(String why);}
    private final Listener listener;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final HandlerThread thread=new HandlerThread("robot-local-audition");
    private final Handler worker;
    private volatile int generation=0;
    private volatile boolean closed=false;
    private AudioRecord recorder;
    private int token=0;
    private final short[] pcm=new short[1600];
    private final SoundAttention policy=new SoundAttention();
    private long lastData=0,lastReport=0;
    AmbientMic(Listener listener){this.listener=listener;thread.start();worker=new Handler(thread.getLooper());}
    void start(){if(closed)return;int ticket=++generation;worker.post(()->startWorker(ticket));}
    void stop(Runnable after){int ticket=++generation;worker.post(()->{release();if(after!=null)main.post(()->{if(!closed&&generation==ticket)after.run();});});}
    void close(){if(closed)return;closed=true;generation++;worker.post(()->{release();thread.quitSafely();});}
    private void startWorker(int ticket){
        release();if(closed||ticket!=generation)return;
        token=ticket;policy.reset();lastData=SystemClock.elapsedRealtime();lastReport=0;
        try{
            int min=AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
            if(min<=0)throw new IllegalStateException("No hay formato de audio local");
            recorder=new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(min,6400));
            if(recorder.getState()!=AudioRecord.STATE_INITIALIZED)throw new IllegalStateException("Micrófono no inicializado");
            recorder.startRecording();
            if(recorder.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IllegalStateException("Micrófono no disponible");
            worker.post(poll);
        }catch(RuntimeException e){error(ticket,"Micrófono no disponible");}
    }
    private final Runnable poll=new Runnable(){@Override public void run(){
        final int ticket=token;
        if(closed||ticket!=generation||recorder==null){release();return;}
        try{
            int n=recorder.read(pcm,0,pcm.length,AudioRecord.READ_NON_BLOCKING);
            long now=SystemClock.elapsedRealtime();
            if(n<0){error(ticket,"Micrófono ocupado o desconectado");return;}
            if(n>0){
                lastData=now;
                boolean muted=false;
                if(Build.VERSION.SDK_INT>=29){
                    AudioRecordingConfiguration config=recorder.getActiveRecordingConfiguration();muted=config!=null&&config.isClientSilenced();
                }
                SoundAttention.Result result=policy.observe(pcm,n);
                Arrays.fill(pcm,(short)0);
                if(now-lastReport>=150||result.trigger){
                    lastReport=now;final boolean silence=muted;final float value=muted?0:result.level;final boolean sound=!muted&&result.trigger;
                    main.post(()->{if(!closed&&ticket==generation)listener.sample(value,sound,silence);});
                }
            }else if(now-lastData>3000){error(ticket,"Sin muestras de micrófono");return;}
            worker.postDelayed(this,75);
        }catch(RuntimeException e){error(ticket,"Captura de audio interrumpida");}
    }};
    private void error(int ticket,String why){release();main.post(()->{if(!closed&&ticket==generation)listener.error(why);});}
    private void release(){
        worker.removeCallbacks(poll);Arrays.fill(pcm,(short)0);
        if(recorder!=null){try{recorder.stop();}catch(RuntimeException ignored){}try{recorder.release();}catch(RuntimeException ignored){}recorder=null;}
    }
}
