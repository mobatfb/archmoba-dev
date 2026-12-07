package com.archmoba.robotruntime;
import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import android.speech.*;
import android.speech.tts.*;
import java.util.*;
import java.util.function.*;
import org.json.JSONObject;

/** Ambient local sensing, bounded on-device recognition, local TTS. Never uses a cloud recognizer. */
final class CompanionVoice {
    static final int OFF=0,ARMED=1,READY=2,HEARING=3,THINKING=4,TALKING=5,ERROR=6;
    interface Observer{void change(int state,String detail);}
    private final Context c;private final Observer observer;private final Supplier<String> name;private final Consumer<Float> level;private final Runnable revoke;
    private final Handler h=new Handler(Looper.getMainLooper());
    private final AmbientMic ambient;
    private SpeechRecognizer recognizer;private TextToSpeech tts;
    private int state=OFF,serial=0,phase=0,failures=0;
    private boolean authorized=false,running=false,followup=false,closed=false,ambientRunning=false;
    private long recognitionBlockedUntil=0,followupUntil=0;
    private volatile int soundSide=SoundBearing.UNKNOWN;private volatile float soundConfidence=0;private volatile String directionMethod="sin datos";
    private volatile float soundLevel=0;private volatile int sounds=0;private volatile String detail="Micrófono apagado";
    CompanionVoice(Context c,Observer observer,Supplier<String> name,Consumer<Float> level,Runnable revoke){
        this.c=c;this.observer=observer;this.name=name;this.level=level;this.revoke=revoke;
        ambient=new AmbientMic(new AmbientMic.Listener(){
            public void sample(float value,boolean sound,boolean silenced,int side,float confidence,String method){
                if(!valid()||!ambientRunning)return;
                soundLevel=silenced?0:value;level.accept(soundLevel);soundSide=side;soundConfidence=confidence;directionMethod=method;
                if(silenced){status(ARMED,"Micrófono no disponible · Android silencia captura");return;}
                if(sound){sounds++;FloatingVisionService.heard(side,confidence,value);h.post(()->{if(valid())BodyRuntime.event("sound.level",value);});}
                else FloatingVisionService.quiet();
                status(sound?HEARING:READY,sound?(side==SoundBearing.FRONT?"Sonido probablemente frontal":side==SoundBearing.REAR?"Sonido probablemente trasero":"Sonido detectado · dirección desconocida"):"Escucha ambiental local");
                BodyProgram policy=BodyRuntime.program();
                if(sound&&(policy==null||policy.voiceRecognize)&&localAvailable()&&SystemClock.elapsedRealtime()>=recognitionBlockedUntil){
                    ambientRunning=false;final int ticket=++phase;
                    status(ARMED,"Preparando reconocimiento local");
                    ambient.stop(()->{if(valid()&&ticket==phase)listen();});
                }
            }
            public void error(String why){
                if(!valid()||!ambientRunning)return;
                ambientRunning=false;level.accept(0f);soundLevel=0;
                status(ERROR,why+" · reintento automático");
                h.postDelayed(()->{if(valid())startAmbient();},5000);
            }
        });
    }
    int state(){return state;}boolean armed(){return authorized;}
    JSONObject snapshot(){JSONObject j=new JSONObject();try{j.put("state",state);j.put("detail",detail);j.put("authorized",authorized);j.put("soundLevel",soundLevel);j.put("soundEvents",sounds);j.put("direction",SoundBearing.label(soundSide));j.put("directionConfidence",soundConfidence);j.put("directionMethod",directionMethod);j.put("localRecognition",localAvailable());}catch(Exception ignored){}return j;}
    private void status(int s,String d){if(state==s&&detail.equals(d))return;state=s;detail=d;observer.change(s,d);}
    void arm(){if(closed||authorized)return;authorized=true;status(ARMED,"Audición autónoma preparada");}
    void resume(){if(closed||!authorized||running)return;running=true;followup=false;failures=0;startAmbient();}
    void pause(String why){
        if(!authorized)return;
        if(running){running=false;clear();}
        status(OFF,why);
    }
    private boolean valid(){return !closed&&authorized&&running&&c.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED;}
    private boolean localAvailable(){try{return Build.VERSION.SDK_INT>=31&&SpeechRecognizer.isOnDeviceRecognitionAvailable(c);}catch(RuntimeException e){return false;}}
    private void startAmbient(){
        if(!valid()||ambientRunning||recognizer!=null||tts!=null)return;
        followup=false;ambientRunning=true;status(ARMED,"Preparando escucha ambiental");ambient.start();
    }
    private void releaseRecognizer(){serial++;if(recognizer!=null){try{recognizer.cancel();recognizer.destroy();}catch(RuntimeException ignored){}recognizer=null;}level.accept(0f);soundLevel=0;}
    private void listen(){
        if(!valid())return;
        if(!localAvailable()){startAmbient();return;}
        releaseRecognizer();final int token=serial;
        try{
            recognizer=SpeechRecognizer.createOnDeviceSpeechRecognizer(c);
            recognizer.setRecognitionListener(new RecognitionListener(){
                private boolean current(){return token==serial&&valid();}
                @Override public void onReadyForSpeech(Bundle b){if(current())status(READY,followup?"Escuchando tu pregunta":"Reconocimiento local · di mi nombre");}
                @Override public void onBeginningOfSpeech(){if(current())status(HEARING,"Detectando voz");}
                @Override public void onRmsChanged(float rms){if(current()){soundLevel=Math.max(0,Math.min(1,(rms+2)/12f));level.accept(soundLevel);}}
                @Override public void onBufferReceived(byte[] b){}
                @Override public void onEndOfSpeech(){if(current()){level.accept(0f);soundLevel=0;status(THINKING,"Procesando voz local");}}
                @Override public void onError(int e){if(current()){
                    releaseRecognizer();
                    if(e==SpeechRecognizer.ERROR_NO_MATCH||e==SpeechRecognizer.ERROR_SPEECH_TIMEOUT||e==SpeechRecognizer.ERROR_RECOGNIZER_BUSY)backToAmbient("Sin voz reconocida",2000);
                    else{recognitionBlockedUntil=SystemClock.elapsedRealtime()+120000;backToAmbient("Reconocimiento local no disponible ("+e+")",3000);}
                }}
                @Override public void onResults(Bundle b){if(current())results(b);}
                @Override public void onPartialResults(Bundle b){}
                @Override public void onEvent(int type,Bundle b){}
            });
            Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE,"es-EC");i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,3);
            i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,false);i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true);
            status(ARMED,"Iniciando reconocimiento local");recognizer.startListening(i);
            h.postDelayed(()->{if(token==serial&&valid()){releaseRecognizer();backToAmbient("Ventana de voz terminada",2000);}},12000);
        }catch(RuntimeException e){releaseRecognizer();recognitionBlockedUntil=SystemClock.elapsedRealtime()+120000;backToAmbient("Reconocimiento local no disponible",3000);}
    }
    private void backToAmbient(String why,long delay){
        followup=false;status(ARMED,why);final int ticket=++phase;
        h.postDelayed(()->{if(valid()&&ticket==phase)startAmbient();},delay);
    }
    private void results(Bundle b){
        ArrayList<String> matches=b==null?null:b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        String heard=matches==null||matches.isEmpty()?"":matches.get(0);
        if(!followup&&matches!=null)for(String m:matches)if(VoiceRules.called(m,name.get())){heard=m;break;}
        releaseRecognizer();
        if(heard==null||heard.trim().isEmpty()){backToAmbient("Sin palabras reconocidas",1500);return;}
        if(VoiceRules.mute(heard)){revoke.run();return;}
        boolean addressed=VoiceRules.called(heard,name.get())||(followup&&SystemClock.elapsedRealtime()<followupUntil);
        if(!addressed){backToAmbient("En espera de mi nombre",1800);return;}
        BodyProgram policy=BodyRuntime.program();followup=true;followupUntil=SystemClock.elapsedRealtime()+(policy==null?25000:policy.voiceFollowup);status(THINKING,"Palabras reconocidas localmente");speak(policy==null?VoiceRules.answer(heard,name.get()):policy.reply(heard,name.get()));
    }
    boolean sayFromBody(String text){
        if(!valid()||!ambientRunning||recognizer!=null||tts!=null)return false;
        ambientRunning=false;followup=false;final int ticket=++phase;status(THINKING,"Preparando iniciativa verbal");
        ambient.stop(()->{if(valid()&&ticket==phase)speak(text);});return true;
    }
    private void speak(String answer){
        if(!valid())return;releaseTts();final int ticket=++phase;status(THINKING,"Preparando voz española");
        try{tts=new TextToSpeech(c,result->h.post(()->{
            if(ticket!=phase||!valid()||tts==null)return;
            if(result!=TextToSpeech.SUCCESS){releaseTts();backToAmbient("Motor de voz no disponible",2500);return;}
            try{
                Set<Voice> voices=tts.getVoices();Voice best=null;
                if(voices!=null)for(Voice v:voices)if("es".equals(v.getLocale().getLanguage())&&!v.isNetworkConnectionRequired()&&(v.getFeatures()==null||!v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED))){if(best==null||"EC".equals(v.getLocale().getCountry()))best=v;}
                if(best==null||tts.setVoice(best)!=TextToSpeech.SUCCESS){releaseTts();backToAmbient("Instala una voz española local",2500);return;}
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener(){
                    @Override public void onStart(String id){h.post(()->{if(ticket==phase&&valid())status(TALKING,"Hablando");});}
                    @Override public void onDone(String id){h.post(()->{
                        if(ticket!=phase||!valid())return;releaseTts();
                        final int next=++phase;status(ARMED,"Esperando respuesta");
                        if(followup&&SystemClock.elapsedRealtime()<followupUntil)h.postDelayed(()->{if(valid()&&next==phase)listen();},850);
                        else backToAmbient("Escucha ambiental",1500);
                    });}
                    @Override public void onError(String id){h.post(()->{if(ticket==phase&&valid()){releaseTts();backToAmbient("No se pudo reproducir voz",2000);}});}
                });
                if(tts.speak(answer,TextToSpeech.QUEUE_FLUSH,null,"robot-"+ticket)==TextToSpeech.ERROR){releaseTts();backToAmbient("Error de voz",2000);}
            }catch(RuntimeException e){releaseTts();backToAmbient("Voz no disponible",2000);}
        }));h.postDelayed(()->{if(ticket==phase&&tts!=null&&valid()){releaseTts();backToAmbient("Tiempo de voz agotado",2000);}},20000);}
        catch(RuntimeException e){releaseTts();backToAmbient("Motor de voz no disponible",2000);}
    }
    private void releaseTts(){if(tts!=null){try{tts.stop();tts.shutdown();}catch(RuntimeException ignored){}tts=null;}}
    private void clear(){phase++;followup=false;ambientRunning=false;h.removeCallbacksAndMessages(null);ambient.stop(null);releaseRecognizer();releaseTts();soundLevel=0;soundSide=SoundBearing.UNKNOWN;soundConfidence=0;level.accept(0f);FloatingVisionService.quiet();}
    void stop(String why){authorized=false;running=false;clear();status(OFF,why);}
    void close(){closed=true;authorized=false;running=false;clear();ambient.close();}
}
