package com.archmoba.robotruntime;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import javax.crypto.*;
import javax.crypto.spec.*;
/** Authenticated ROBOT2 frame codec, independent of Android and testable on a JVM. */
final class BackupCodec {
    static final int MAX_FRAME=24*1024*1024;
    private static final byte[] MAGIC="ROBOT2".getBytes(StandardCharsets.US_ASCII);
    static SecretKeySpec derive(char[] password,byte[] salt)throws Exception{
        if(salt.length!=16)throw new IOException("Salt");
        PBEKeySpec p=new PBEKeySpec(password,salt,310000,256);
        try{return new SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(p).getEncoded(),"AES");}finally{p.clearPassword();}
    }
    static Cipher cipher(int mode,SecretKeySpec key,byte[] prefix,int seq)throws Exception{
        if(prefix.length!=8||seq<0)throw new IOException("Frame nonce");
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(mode,key,new GCMParameterSpec(128,ByteBuffer.allocate(12).put(prefix).putInt(seq).array()));
        c.updateAAD(MAGIC);c.updateAAD(ByteBuffer.allocate(4).putInt(seq).array());return c;
    }
    static void write(DataOutputStream out,SecretKeySpec key,byte[] prefix,int seq,byte[] raw)throws Exception{
        if(raw.length>MAX_FRAME)throw new IOException("Frame too large");
        byte[] encrypted=cipher(Cipher.ENCRYPT_MODE,key,prefix,seq).doFinal(raw);
        out.writeInt(encrypted.length);out.write(encrypted);
    }
    static byte[] read(DataInputStream in,SecretKeySpec key,byte[] prefix,int seq,int size)throws Exception{
        if(size<16||size>MAX_FRAME+16)throw new IOException("Invalid frame size");
        byte[] encrypted=new byte[size];in.readFully(encrypted);
        return cipher(Cipher.DECRYPT_MODE,key,prefix,seq).doFinal(encrypted);
    }
}
