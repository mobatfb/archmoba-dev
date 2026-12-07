package com.archmoba.robotruntime;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
/** FUTUREO-MOTOR1: low-power, bounded, non-latching pulse; never raw device commands. */
final class MotorProtocol {
    private static final byte[] READY="FTR1:READY:DEADMAN".getBytes(StandardCharsets.US_ASCII);
    static boolean ready(byte[] v){return Arrays.equals(READY,v);}
    static boolean valid(int left,int right,int ms){return left>=-20&&left<=20&&right>=-20&&right<=20&&ms>=50&&ms<=250;}
    static byte[] packet(int left,int right,int ms){
        if(!valid(left,right,ms))throw new IllegalArgumentException("pulse");
        return ByteBuffer.allocate(6).order(ByteOrder.LITTLE_ENDIAN).put((byte)'F').put((byte)1).put((byte)left).put((byte)right).putShort((short)ms).array();
    }
}
