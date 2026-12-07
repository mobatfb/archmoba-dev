package com.archmoba.robotruntime;
import java.util.Arrays;
import java.nio.charset.StandardCharsets;
public final class MotorProtocolTest {
 public static void main(String[] args){
  if(!MotorProtocol.valid(-20,20,250)||MotorProtocol.valid(21,0,100)||MotorProtocol.valid(0,0,251)||MotorProtocol.valid(0,0,49))throw new AssertionError("pulse limits");
  if(!Arrays.equals(MotorProtocol.packet(-20,20,250),new byte[]{70,1,-20,20,(byte)250,0}))throw new AssertionError("wire format");
  if(!MotorProtocol.ready("FTR1:READY:DEADMAN".getBytes(StandardCharsets.US_ASCII))||MotorProtocol.ready("READY".getBytes(StandardCharsets.US_ASCII)))throw new AssertionError("handshake");
  System.out.println("Bounded motor protocol OK");
 }
}
