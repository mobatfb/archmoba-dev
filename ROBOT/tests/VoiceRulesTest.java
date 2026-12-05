package com.archmoba.robotruntime;
public final class VoiceRulesTest {
    private static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        check(VoiceRules.called("Hola, FUTUREO","Otro"));check(VoiceRules.called("Hola, Álex","Alex"));check(!VoiceRules.called("alejandro","Alex"));
        check(VoiceRules.mute("Futureo, deja de escuchar"));check(VoiceRules.answer("FUTUREO me escuchas","Otro").contains("reconocido"));
        check(VoiceRules.answer("hola","Otro").startsWith("Hola"));check(VoiceRules.answer("algo desconocido","Otro").contains("aprendiendo"));System.out.println("VoiceRules OK");
    }
}
