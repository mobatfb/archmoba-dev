package com.archmoba.robotruntime;
import java.text.Normalizer;
import java.util.Locale;
final class VoiceRules {
    static String normalize(String s){
        return s==null?"":Normalizer.normalize(s.toLowerCase(Locale.ROOT),Normalizer.Form.NFD).replaceAll("\\p{M}+","").replaceAll("[^\\p{L}\\p{N}]+"," ").trim();
    }
    static boolean called(String text,String name){
        String s=" "+normalize(text)+" ",n=normalize(name);
        return s.contains(" futureo ")||s.contains(" futuro ")||(!n.isEmpty()&&s.contains(" "+n+" "));
    }
    static boolean mute(String text){
        String q=normalize(text);return q.contains("apaga el microfono")||q.contains("deja de escuchar")||q.contains("no me escuches");
    }
    static String answer(String text,String name){
        String q=" "+normalize(text)+" ",n=normalize(name);
        if(!n.isEmpty())q=q.replace(" "+n+" "," ");
        q=q.replace(" futureo "," ").replace(" futuro "," ").trim();
        if(q.isEmpty()||q.equals("oye"))return "Aquí estoy. ¿Qué me quieres decir?";
        if(q.contains("me escuchas")||q.contains("estas ahi"))return "Sí, he reconocido tu voz.";
        if(q.contains("como te llamas")||q.contains("tu nombre")||q.contains("quien eres"))return "Soy "+name+", tu robot de compañía.";
        if(q.contains("como estas"))return "Estoy activo y listo para acompañarte.";
        if(q.contains("buenos dias"))return "Buenos días. Espero que tengas un gran día.";
        if(q.contains("buenas noches"))return "Buenas noches. Que descanses.";
        if(q.contains("hola")||q.contains("buenas"))return "Hola. Me alegra escucharte.";
        if(q.contains("gracias"))return "Con gusto.";
        if(q.contains("adios")||q.contains("hasta luego"))return "Hasta luego.";
        return "Te he escuchado, aunque todavía estoy aprendiendo a responder a más preguntas.";
    }
}
