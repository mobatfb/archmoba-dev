package com.archmoba.robotruntime;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
public final class BackupPasswordTest {
    static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
    static byte[] data(long revision,int exp,int imp){return ("schema=1\nrevision="+revision+"\nexportMinLength="+exp+"\nimportMinLength="+imp+"\n").getBytes(StandardCharsets.US_ASCII);}
    public static void main(String[] args)throws Exception{
        BackupPassword initial=BackupPassword.parse(data(1,8,8));
        for(int n=0;n<8;n++){check(!initial.valid(new char[n],true),"short export");check(!initial.valid(new char[n],false),"short import");}
        initial.require("aB123456".toCharArray(),true);initial.require("aB123456".toCharArray(),false);
        BackupPassword next=BackupPassword.select(initial,BackupPassword.parse(data(2,10,8)));
        check(!next.valid(new char[8],true),"updated export minimum");
        check(next.valid(new char[8],false),"old backup stays importable");
        check(next.valid(new char[10],true),"new export");
        try{BackupPassword.select(next,initial);throw new AssertionError("rollback");}catch(IOException expected){}
        try{BackupPassword.select(initial,BackupPassword.parse(data(1,10,8)));throw new AssertionError("same revision changed");}catch(IOException expected){}
        try{BackupPassword.parse(data(3,0,0));throw new AssertionError("empty password");}catch(IOException expected){}
        try{BackupPassword.parse(data(3,8,12));throw new AssertionError("incompatible import minimum");}catch(IOException expected){}
        try{BackupPassword.parse(("schema=1\nrevision=3\nexportMinLength=8\nimportMinLength=8\nunknown=1\n").getBytes(StandardCharsets.US_ASCII));throw new AssertionError("unknown field");}catch(IOException expected){}
        check(!initial.valid(null,true),"null password");
        check(!initial.valid(new char[1025],true),"input too large");
        System.out.println("Remote backup password policy OK");
    }
}
