package com.archmoba.robotruntime;
import java.io.IOException;

/** Shared password length policy for the UI and encrypted backup operations. */
final class BackupPassword {
    static final int MIN_LENGTH=8;
    static boolean valid(char[] password){return password!=null&&password.length>=MIN_LENGTH;}
    static void require(char[] password)throws IOException{
        if(!valid(password))throw new IOException("Mínimo "+MIN_LENGTH+" caracteres");
    }
}
