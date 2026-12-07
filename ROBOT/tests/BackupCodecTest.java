package com.archmoba.robotruntime;
import java.io.*;
import java.util.*;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
public final class BackupCodecTest {
    interface Checked{void run()throws Exception;}
    static void rejects(Checked c)throws Exception{try{c.run();}catch(Exception expected){return;}throw new AssertionError("Accepted invalid frame");}
    static byte[] read(byte[] b,SecretKeySpec k,byte[] p,int seq)throws Exception{
        DataInputStream in=new DataInputStream(new ByteArrayInputStream(b));return BackupCodec.read(in,k,p,seq,in.readInt());
    }
    public static void main(String[] args)throws Exception{
        byte[] salt=new byte[16],prefix=new byte[8];new java.security.SecureRandom().nextBytes(salt);new java.security.SecureRandom().nextBytes(prefix);
        SecretKeySpec key=BackupCodec.derive("test-password".toCharArray(),salt),wrong=BackupCodec.derive("wrong-password".toCharArray(),salt);
        byte[] raw="Identity, recuerdos y conocimiento: futuro".getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();BackupCodec.write(new DataOutputStream(bytes),key,prefix,7,raw);byte[] frame=bytes.toByteArray();
        if(!Arrays.equals(raw,read(frame,key,prefix,7)))throw new AssertionError("Round trip");
        rejects(()->read(frame,wrong,prefix,7));rejects(()->read(frame,key,prefix,8));
        byte[] modified=frame.clone();modified[modified.length-1]^=1;rejects(()->read(modified,key,prefix,7));
        rejects(()->read(Arrays.copyOf(frame,frame.length-1),key,prefix,7));
        rejects(()->BackupCodec.read(new DataInputStream(new ByteArrayInputStream(frame)),key,prefix,7,BackupCodec.MAX_FRAME+17));
        System.out.println("BackupCodec: round trip and five rejection checks passed");
    }
}
