package com.archmoba.robotruntime;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Bounded, declarative behavior interpreter. No executable downloads or reflection. */
final class BodyProgram {
    static final int MAX_BYTES=32768;
    static final Set<String> EVENTS=new HashSet<>(Arrays.asList("sound.level","visual.motion","visual.brightness","visual.contrast","sensor.light","sensor.proximity","sensor.motion","sensor.rotation","sensor.pressure","system.battery","system.tick"));
    static final Set<String> ACTIONS=new HashSet<>(Arrays.asList("curious","look","vibrate","speak","notify"));
    final long revision,visionDwell,visionIdle,visionMax,soundCooldown,soundHold,voiceFollowup;
    final double soundLevel,soundConfidence,visionMotion;
    final boolean soundExplore,voiceRecognize;
    final String fallback,content;
    final List<Rule> rules;
    final List<String[]> replies;
    final Map<String,Model> models;
    private BodyProgram(Properties p,String content)throws IOException{
        this.content=content;
        if(!"1".equals(p.getProperty("schema")))throw new IOException("Esquema de programa incompatible");
        revision=integer(p,"revision",1,Long.MAX_VALUE);
        visionDwell=integer(p,"vision.minDwellMs",4000,120000);
        visionIdle=integer(p,"vision.idleMs",3000,120000);
        visionMax=integer(p,"vision.maxDwellMs",visionDwell,300000);
        visionMotion=number(p,"vision.motionThreshold",.005,.3);
        soundLevel=number(p,"sound.minLevel",.06,.9);
        soundConfidence=number(p,"sound.minConfidence",.52,.95);
        soundCooldown=integer(p,"sound.cooldownMs",3000,120000);
        soundHold=integer(p,"sound.holdMs",3000,120000);
        soundExplore=flag(p,"sound.exploreUnknown");
        voiceRecognize=flag(p,"voice.recognize");
        voiceFollowup=integer(p,"voice.followupMs",3000,45000);
        fallback=string(p,"voice.fallback",240);
        List<String> names=new ArrayList<>(p.stringPropertyNames());Collections.sort(names);
        List<Rule> rr=new ArrayList<>();List<String[]> vv=new ArrayList<>();Map<String,Model> mm=new LinkedHashMap<>();
        Set<String> keys=new HashSet<>(Arrays.asList("schema","revision","vision.minDwellMs","vision.idleMs","vision.maxDwellMs","vision.motionThreshold","sound.minLevel","sound.minConfidence","sound.cooldownMs","sound.holdMs","sound.exploreUnknown","voice.recognize","voice.followupMs","voice.fallback"));
        for(String key:names){
            if(keys.contains(key))continue;
            String value=string(p,key,1024);
            if(key.matches("rule\\.[0-9]{2}")){
                if(rr.size()>=32)throw new IOException("Demasiadas reglas");
                String[] v=value.split("\\|",-1);if(v.length!=6||!EVENTS.contains(v[0])||!Arrays.asList("ge","le","gt","lt","eq").contains(v[1])||!ACTIONS.contains(v[3]))throw new IOException("Regla inválida: "+key);
                double threshold=Double.parseDouble(v[2]);long cooldown=Long.parseLong(v[5]);
                if(!Double.isFinite(threshold)||Math.abs(threshold)>1e12||cooldown<3000||cooldown>3600000||v[4].length()>160)throw new IOException("Límites de regla");
                if("look".equals(v[3])&&!Arrays.asList("front","rear","other").contains(v[4]))throw new IOException("Destino de cámara inválido");
                if("vibrate".equals(v[3])&&(Long.parseLong(v[4])<20||Long.parseLong(v[4])>400))throw new IOException("Vibración fuera de límites");
                rr.add(new Rule(key,v[0],v[1],threshold,v[3],v[4],cooldown));
            }else if(key.matches("reply\\.[0-9]{2}")){
                String[] v=value.split("\\|",-1);if(v.length!=2||v[0].length()>100||v[1].length()>240||v[1].isEmpty())throw new IOException("Respuesta inválida");
                if(vv.size()>=48)throw new IOException("Demasiadas respuestas");vv.add(v);
            }else if(key.matches("model\\.[a-z][a-z0-9_-]{0,30}")){
                if(mm.size()>=12)throw new IOException("Demasiados modelos");
                String[] parts=value.split("\\|",-1);if(parts.length!=2)throw new IOException("Modelo inválido");
                String[] raw=parts[0].split(",");if(raw.length==0||raw.length>32)throw new IOException("Dimensión de modelo");
                double[] weights=new double[raw.length];for(int i=0;i<raw.length;i++){weights[i]=Double.parseDouble(raw[i]);if(!Double.isFinite(weights[i])||Math.abs(weights[i])>100)throw new IOException("Peso inválido");}
                double bias=Double.parseDouble(parts[1]);if(!Double.isFinite(bias)||Math.abs(bias)>100)throw new IOException("Sesgo inválido");
                mm.put(key.substring(6),new Model(weights,bias));
            }else throw new IOException("Campo desconocido: "+key);
        }
        rules=Collections.unmodifiableList(rr);replies=Collections.unmodifiableList(vv);models=Collections.unmodifiableMap(mm);
    }
    static BodyProgram parse(byte[] data)throws IOException{
        if(data==null||data.length==0||data.length>MAX_BYTES)throw new IOException("Programa fuera de límites");
        String raw=new String(data,StandardCharsets.UTF_8);
        Properties p=new Properties(){@Override public synchronized Object put(Object key,Object value){if(containsKey(key))throw new IllegalArgumentException("Campo duplicado");return super.put(key,value);}};
        try{p.load(new StringReader(raw));return new BodyProgram(p,raw);}catch(RuntimeException e){throw new IOException("Programa inválido",e);}
    }
    static BodyProgram accept(BodyProgram old,BodyProgram next)throws IOException{
        if(next==null||old!=null&&(next.revision<old.revision||(next.revision==old.revision&&!next.content.equals(old.content))))throw new IOException("Revisión anterior o modificada sin incrementar revision");return next;
    }
    private static String string(Properties p,String k,int max)throws IOException{String s=p.getProperty(k);if(s==null||s.length()>max)throw new IOException("Campo inválido: "+k);return s;}
    private static long integer(Properties p,String k,long min,long max)throws IOException{long x=Long.parseLong(string(p,k,25));if(x<min||x>max)throw new IOException("Límite: "+k);return x;}
    private static double number(Properties p,String k,double min,double max)throws IOException{double x=Double.parseDouble(string(p,k,25));if(!Double.isFinite(x)||x<min||x>max)throw new IOException("Límite: "+k);return x;}
    private static boolean flag(Properties p,String k)throws IOException{String x=string(p,k,5);if(!"true".equals(x)&&!"false".equals(x))throw new IOException("Bandera: "+k);return Boolean.parseBoolean(x);}
    String reply(String text,String name){
        String q=" "+VoiceRules.normalize(text)+" ",n=VoiceRules.normalize(name);
        if(!n.isEmpty())q=q.replace(" "+n+" "," ");
        q=q.replace(" futureo "," ").replace(" futuro "," ").trim();
        for(String[] rule:replies)for(String phrase:rule[0].split(";",-1)){
            String normalized=VoiceRules.normalize(phrase);
            if(normalized.isEmpty()?q.isEmpty():(" "+q+" ").contains(" "+normalized+" "))return rule[1].replace("{name}",name);
        }
        return fallback.replace("{name}",name);
    }
    static final class Rule{
        final String id,event,op,action,arg;final double threshold;final long cooldown;
        Rule(String id,String event,String op,double threshold,String action,String arg,long cooldown){this.id=id;this.event=event;this.op=op;this.threshold=threshold;this.action=action;this.arg=arg;this.cooldown=cooldown;}
        boolean match(String event,double v){if(!this.event.equals(event)||!Double.isFinite(v))return false;switch(op){case "ge":return v>=threshold;case "le":return v<=threshold;case "gt":return v>threshold;case "lt":return v<threshold;default:return v==threshold;}}
    }
    static final class Model{
        final double[] weights;final double bias;
        Model(double[] w,double b){weights=w;bias=b;}
        double evaluate(double[] v){if(v.length!=weights.length)throw new IllegalArgumentException("Dimensión incompatible");double x=bias;for(int i=0;i<v.length;i++){if(!Double.isFinite(v[i])||Math.abs(v[i])>1000)throw new IllegalArgumentException("Entrada fuera de límites");x+=v[i]*weights[i];}return 1/(1+Math.exp(-Math.max(-60,Math.min(60,x))));}
    }
}
