package com.archmoba.robotruntime;
import java.io.IOException;
public final class BackupPasswordTest {
    public static void main(String[] args)throws Exception{
        for(int n=0;n<8;n++){
            char[] p=new char[n];
            if(BackupPassword.valid(p))throw new AssertionError("accepted "+n);
            try{BackupPassword.require(p);throw new AssertionError("accepted short password");}catch(IOException expected){}
        }
        if(BackupPassword.valid(null))throw new AssertionError("null password");
        BackupPassword.require("aB123456".toCharArray());
        BackupPassword.require("abcdefghijklmnop".toCharArray());
        System.out.println("Backup password minimum 8 OK");
    }
}
