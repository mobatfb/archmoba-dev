package com.archmoba.robotruntime;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.io.IOException;
public final class BodyProgramTest{
    static void check(boolean b,String reason){if(!b)throw new AssertionError(reason);}
    public static void main(String[] args)throws Exception{
        byte[] raw=Files.readAllBytes(Paths.get(args[0]));BodyProgram p=BodyProgram.parse(raw);
        check(p.rules.size()>=2,"rules loaded");
        check(p.reply("Futureo me escuchas","Futureo").contains("reconocido"),"remote voice answer");
        check(p.rules.get(0).match("sound.level",.5),"sound rule");
        check(!p.rules.get(0).match("visual.motion",.5),"event separation");
        check(p.models.get("activity").evaluate(new double[]{1,1})>p.models.get("activity").evaluate(new double[]{0,0}),"feature model");
        String s=new String(raw,StandardCharsets.UTF_8);
        BodyProgram next=BodyProgram.parse(s.replace("revision=1","revision=2").replace("sound.minLevel=0.13","sound.minLevel=0.25").getBytes(StandardCharsets.UTF_8));
        check(BodyProgram.accept(p,next).soundLevel==.25,"live update");
        try{BodyProgram.accept(next,p);throw new AssertionError("rollback");}catch(IOException expected){}
        try{BodyProgram.parse((s+"rule.98=sound.level|ge|0|exec|anything|3000\n").getBytes(StandardCharsets.UTF_8));throw new AssertionError("arbitrary execution");}catch(IOException expected){}
        try{BodyProgram.parse((s+"revision=5\n").getBytes(StandardCharsets.UTF_8));throw new AssertionError("duplicate key");}catch(IOException expected){}
        System.out.println("Body API program tests OK");
    }
}
