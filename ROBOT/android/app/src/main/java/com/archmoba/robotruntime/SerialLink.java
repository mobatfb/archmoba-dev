package com.archmoba.robotruntime;
import android.hardware.usb.*;
import android.os.SystemClock;
import com.hoho.android.usbserial.driver.*;
import java.io.*;
import java.nio.charset.StandardCharsets;

/** Recognized single-port USB serial bridges; only bounded line I/O. */
final class SerialLink implements AutoCloseable {
    private final UsbSerialPort port;
    private final byte[] buffer=new byte[256];
    private final ByteArrayOutputStream line=new ByteArrayOutputStream();
    private int offset=0,available=0;
    private SerialLink(UsbSerialPort p){port=p;}
    private static UsbSerialDriver driver(UsbDevice d){
        try{
            UsbSerialDriver p=UsbSerialProber.getDefaultProber().probeDevice(d);
            if(p==null||p.getPorts().size()!=1)return null;
            if(p instanceof CdcAcmSerialDriver||p instanceof Ch34xSerialDriver||p instanceof FtdiSerialDriver||p instanceof Cp21xxSerialDriver)return p;
        }catch(RuntimeException ignored){}return null;
    }
    static String kind(UsbDevice d){
        UsbSerialDriver p=driver(d);if(p instanceof CdcAcmSerialDriver)return "cdc-acm";
        if(p instanceof Ch34xSerialDriver)return "ch34x";if(p instanceof FtdiSerialDriver)return "ftdi";if(p instanceof Cp21xxSerialDriver)return "cp210x";return "";
    }
    static SerialLink open(UsbManager manager,UsbDevice device,int baud)throws IOException{
        if(!manager.hasPermission(device))throw new IOException("USB permission");
        UsbSerialDriver d=driver(device);if(d==null)throw new IOException("Serial driver unavailable");
        UsbDeviceConnection connection=manager.openDevice(device);if(connection==null)throw new IOException("USB busy");
        UsbSerialPort port=d.getPorts().get(0);boolean ok=false;
        try{port.open(connection);port.setParameters(baud,8,UsbSerialPort.STOPBITS_1,UsbSerialPort.PARITY_NONE);
            // DTR may reset some boards. This is disclosed before the owner authorizes the link.
            try{port.setDTR(true);}catch(UnsupportedOperationException ignored){}
            ok=true;return new SerialLink(port);
        }finally{if(!ok){try{port.close();}catch(Exception ignored){}connection.close();}}
    }
    String readLine(long timeout)throws IOException{
        long end=SystemClock.elapsedRealtime()+timeout;
        while(SystemClock.elapsedRealtime()<end){
            if(offset>=available){available=port.read(buffer,(int)Math.max(1,Math.min(200,end-SystemClock.elapsedRealtime())));offset=0;if(available<=0)continue;}
            while(offset<available){
                int v=buffer[offset++]&255;
                if(v==10){String s=new String(line.toByteArray(),StandardCharsets.UTF_8).trim();line.reset();if(!s.isEmpty())return s;}
                else if(v!=13){if(line.size()>=4096){line.reset();throw new IOException("Frame too large");}line.write(v);}
            }
        }return null;
    }
    void sendLine(String s)throws IOException{
        if(s==null||s.isEmpty()||s.length()>512||s.indexOf('\n')>=0||s.indexOf('\r')>=0)throw new IOException("Invalid frame");
        byte[] bytes=(s+"\n").getBytes(StandardCharsets.UTF_8);if(bytes.length>1024)throw new IOException("Frame too large");port.write(bytes,600);
    }
    @Override public void close(){try{port.close();}catch(Exception ignored){}}
}
