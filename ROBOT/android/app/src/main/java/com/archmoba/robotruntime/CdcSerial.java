package com.archmoba.robotruntime;

import android.hardware.usb.*;
import android.os.SystemClock;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;

/** One CDC-ACM serial port. No arbitrary USB transfers exposed to the brain. */
final class CdcSerial implements AutoCloseable {
    private final UsbDeviceConnection connection;
    private final UsbInterface control,data;
    private final UsbEndpoint input,output;
    private final byte[] buffer=new byte[256];
    private final ByteArrayOutputStream line=new ByteArrayOutputStream();
    private int offset=0,available=0;
    private CdcSerial(UsbDeviceConnection c,UsbInterface a,UsbInterface b,UsbEndpoint in,UsbEndpoint out){connection=c;control=a;data=b;input=in;output=out;}
    private static UsbInterface[] interfaces(UsbDevice d){
        UsbInterface a=null,b=null;
        for(int i=0;i<d.getInterfaceCount();i++){
            UsbInterface v=d.getInterface(i);
            if(v.getInterfaceClass()==UsbConstants.USB_CLASS_COMM&&v.getInterfaceSubclass()==2){if(a!=null)return null;a=v;}
            if(v.getInterfaceClass()==UsbConstants.USB_CLASS_CDC_DATA){if(b!=null)return null;b=v;}
        }
        return a==null||b==null?null:new UsbInterface[]{a,b};
    }
    static boolean supports(UsbDevice d){return interfaces(d)!=null;}
    static CdcSerial open(UsbManager manager,UsbDevice device,int baud)throws IOException{
        if(!manager.hasPermission(device))throw new IOException("USB permission");
        UsbInterface[] pair=interfaces(device);if(pair==null)throw new IOException("CDC not supported");
        UsbEndpoint in=null,out=null;
        for(int i=0;i<pair[1].getEndpointCount();i++){
            UsbEndpoint e=pair[1].getEndpoint(i);
            if(e.getType()!=UsbConstants.USB_ENDPOINT_XFER_BULK)continue;
            if(e.getDirection()==UsbConstants.USB_DIR_IN){if(in!=null)throw new IOException("Ambiguous input");in=e;}
            else {if(out!=null)throw new IOException("Ambiguous output");out=e;}
        }
        if(in==null||out==null)throw new IOException("No serial endpoints");
        UsbDeviceConnection c=manager.openDevice(device);if(c==null)throw new IOException("USB busy");
        boolean ok=false;
        try{
            if(!c.claimInterface(pair[0],false)||!c.claimInterface(pair[1],false))throw new IOException("CDC claim");
            byte[] setup=ByteBuffer.allocate(7).order(ByteOrder.LITTLE_ENDIAN).putInt(baud).put((byte)0).put((byte)0).put((byte)8).array();
            if(c.controlTransfer(0x21,0x20,0,pair[0].getId(),setup,setup.length,600)!=7)throw new IOException("CDC baud");
            if(c.controlTransfer(0x21,0x22,1,pair[0].getId(),null,0,600)<0)throw new IOException("CDC DTR");
            ok=true;return new CdcSerial(c,pair[0],pair[1],in,out);
        }finally{if(!ok)c.close();}
    }
    String readLine(long timeout)throws IOException{
        long end=SystemClock.elapsedRealtime()+timeout;
        while(SystemClock.elapsedRealtime()<end){
            if(offset>=available){
                available=connection.bulkTransfer(input,buffer,buffer.length,(int)Math.max(1,Math.min(200,end-SystemClock.elapsedRealtime())));
                offset=0;if(available<=0)continue;
            }
            while(offset<available){
                int v=buffer[offset++]&255;
                if(v==10){String s=new String(line.toByteArray(),StandardCharsets.UTF_8).trim();line.reset();if(!s.isEmpty())return s;}
                else if(v!=13){if(line.size()>=4096){line.reset();throw new IOException("Frame too large");}line.write(v);}
            }
        }
        return null;
    }
    void sendLine(String s)throws IOException{
        if(s==null||s.isEmpty()||s.length()>512||s.indexOf('\n')>=0||s.indexOf('\r')>=0)throw new IOException("Invalid frame");
        byte[] bytes=(s+"\n").getBytes(StandardCharsets.UTF_8);
        if(bytes.length>1024||connection.bulkTransfer(output,bytes,bytes.length,600)!=bytes.length)throw new IOException("Incomplete write");
    }
    @Override public void close(){try{connection.releaseInterface(data);connection.releaseInterface(control);}catch(RuntimeException ignored){}connection.close();}
}
