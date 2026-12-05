package com.archmoba.robotruntime;
import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import android.speech.*;
import android.speech.tts.*;
import java.util.*;
import java.util.function.*;

final class CompanionVoice {
    static final int OFF=0,ARMED=1,READY=2,HEARING=3,THINKING=4,TALKING=5,ERROR=6;
    interface Observer{void change(int state,String detail);}
    private final Context c;private final Observer observer;private final Supplier<String> name;private final Consumer<Float> level;
    private final Handler h=new Handler(Looper.getMainLooper());
    private SpeechRecognizer recognizer;private TextToSpeech tts;
    private int mode=0,state=OFF,session=0,serial=0,failures=0;
    private long deadline=0;private boolean started=false,followup=false,closed=false;
    private final Runnable expiry=()->stop("Micrófono apagado · sesión terminada");
    CompanionVoice(Context c,Observer observer,Supplier<String> name,Consumer<Float> level){this.c=c;this.observer=observer;this.name=name;this.level=level;}
    int state(){return state;}boolean armed(){return mode!=0;}
    private void status(int s,String d){state=s;observer.change(s,d);}
    void arm(int requested){
        if(closed)return;
        mode=requested==2?2:1;started=false;followup=false;failures=0;deadline=SystemClock.elapsedRealtime()+30000;
        h.postDelayed(expiry,30000);status(ARMED,"Preparado · ve a Inicio");
    }
    void hostShown(){if(started)stop("Micrófono apagado · robot abierto");}
    void hostHidden(){
        if(mode==0||started)return;
        started=true;long duration=mode==1?300000:45000;deadline=SystemClock.elapsedRealtime()+duration;h.removeCallbacks(expiry);h.postDelayed(expiry,duration);h.postDelayed(this::listen,500);
    }
    private boolean valid(){return !closed&&mode!=0&&started&&SystemClock.elapsedRealtime()<deadline&&c.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED;}
    private void releaseRecognizer(){
        serial++;if(recognizer!=null){try{recognizer.cancel();recognizer.destroy();}catch(RuntimeException ignored){}recognizer=null;}level.accept(0f);
    }
    private void listen(){
        if(!valid()){stop("Micrófono apagado");return;}
        releaseRecognizer();final int token=serial;
        try{
            if(mode==1){if(Build.VERSION.SDK_INT<31||!SpeechRecognizer.isOnDeviceRecognitionAvailable(c)){fail("Reconocimiento local no instalado");return;}recognizer=SpeechRecognizer.createOnDeviceSpeechRecognizer(c);}
            else{if(!SpeechRecognizer.isRecognitionAvailable(c)){fail("Servicio de reconocimiento no disponible");return;}recognizer=SpeechRecognizer.createSpeechRecognizer(c);}
            recognizer.setRecognitionListener(new RecognitionListener(){
                private boolean current(){return token==serial&&valid();}
                @Override public void onReadyForSpeech(Bundle b){if(current())status(READY,followup?"Escuchando tu pregunta":"Micrófono activo · escuchando");}
                @Override public void onBeginningOfSpeech(){if(current())status(HEARING,"Detectando voz");}
                @Override public void onRmsChanged(float rms){if(current())level.accept(Math.max(0,Math.min(1,(rms+2)/12f)));}
                @Override public void onBufferReceived(byte[] b){}
                @Override public void onEndOfSpeech(){if(current()){level.accept(0f);status(THINKING,"Procesando voz");}}
                @Override public void onError(int e){if(current()){releaseRecognizer();followup=false;if(e==SpeechRecognizer.ERROR_NO_MATCH||e==SpeechRecognizer.ERROR_SPEECH_TIMEOUT||e==SpeechRecognizer.ERROR_RECOGNIZER_BUSY)retry("Sin voz reconocida");else fail("Reconocimiento no disponible (error "+e+")");}}
                @Override public void onResults(Bundle b){if(current())results(b);}
                @Override public void onPartialResults(Bundle b){}
                @Override public void onEvent(int type,Bundle b){}
            });
            Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE,"es-EC");i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,3);i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,false);
            if(mode==1)i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true);
            status(ARMED,"Iniciando micrófono");recognizer.startListening(i);
            h.postDelayed(()->{if(token==serial&&valid()){releaseRecognizer();followup=false;retry("Tiempo de escucha agotado");}},16000);
        }catch(RuntimeException e){fail("No se pudo iniciar reconocimiento");}
    }
    private void retry(String m){
        if(mode==1&&valid()&&++failures<=8){status(ARMED,"Pausa de escucha · "+m);h.postDelayed(this::listen,Math.min(5000,900L*failures));}
        else fail(m+" · inicia otra sesión");
    }
    private void results(Bundle b){
        ArrayList<String> matches=b==null?null:b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        String heard=matches==null||matches.isEmpty()?"":matches.get(0);
        if(mode==1&&!followup&&matches!=null)for(String m:matches)if(VoiceRules.called(m,name.get())){heard=m;break;}
        releaseRecognizer();if(heard==null||heard.trim().isEmpty()){retry("No se reconocieron palabras");return;}
        failures=0;if(VoiceRules.mute(heard)){stop("Micrófono apagado por voz");return;}
        if(mode==1&&!followup&&!VoiceRules.called(heard,name.get())){status(ARMED,"En espera del nombre");h.postDelayed(this::listen,900);return;}
        status(THINKING,"Palabras reconocidas");followup=mode==1;
        speak(VoiceRules.answer(heard,name.get()));
    }
    private void speak(String answer){
        if(!valid())return;releaseTts();final int ticket=session;status(THINKING,"Preparando voz española");
        try{tts=new TextToSpeech(c,result->h.post(()->{
            if(ticket!=session||!valid()||tts==null)return;
            if(result!=TextToSpeech.SUCCESS){fail("Motor de voz no disponible");return;}
            try{
                Set<Voice> voices=tts.getVoices();Voice best=null;
                if(voices!=null)for(Voice v:voices)if("es".equals(v.getLocale().getLanguage())&&!v.isNetworkConnectionRequired()&&(v.getFeatures()==null||!v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED))){
                    if(best==null||"EC".equals(v.getLocale().getCountry()))best=v;
                }
                if(best==null||tts.setVoice(best)!=TextToSpeech.SUCCESS){fail("Instala una voz española local de Android");return;}
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener(){
                    @Override public void onStart(String id){h.post(()->{if(ticket==session&&valid())status(TALKING,"Hablando");});}
                    @Override public void onDone(String id){h.post(()->{if(ticket==session&&valid()){releaseTts();if(mode==2)stop("Consulta terminada · micrófono apagado");else{status(ARMED,"Preparando siguiente turno");h.postDelayed(CompanionVoice.this::listen,750);}}});}
                    @Override public void onError(String id){h.post(()->{if(ticket==session&&valid())fail("No se pudo reproducir la voz");});}
                });
                if(tts.speak(answer,TextToSpeech.QUEUE_FLUSH,null,"robot-"+ticket)==TextToSpeech.ERROR)fail("Error al hablar");
            }catch(RuntimeException e){fail("Error en la voz española");}
        }));h.postDelayed(()->{if(ticket==session&&tts!=null&&valid())fail("La voz no respondió");},20000);}catch(RuntimeException e){fail("Motor de voz no disponible");}
    }
    private void releaseTts(){if(tts!=null){try{tts.stop();tts.shutdown();}catch(RuntimeException ignored){}tts=null;}}
    void stop(String detail){finish(OFF,detail);}
    private void fail(String detail){finish(ERROR,detail);}
    private void finish(int s,String detail){
        mode=0;started=false;followup=false;session++;h.removeCallbacksAndMessages(null);releaseRecognizer();releaseTts();status(s,detail);
    }
    void close(){closed=true;mode=0;session++;h.removeCallbacksAndMessages(null);releaseRecognizer();releaseTts();}
}
