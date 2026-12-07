package com.archmoba.robotruntime;
import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;

final class FaceBubble extends View {
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final RectF shell=new RectF(6,6,94,94),inner=new RectF(10,10,90,90),art=new RectF(12,12,88,88);
    private final Path path=new Path();private Bitmap image;private int state=CompanionVoice.OFF;private float volume=0;private String brainState=BrainFaceState.UNKNOWN;
    private long blinkAt=SystemClock.uptimeMillis()+2500;
    FaceBubble(Context c){super(c);setLayerType(View.LAYER_TYPE_SOFTWARE,null);setFocusable(false);}
    void setImageBitmap(Bitmap b){image=b;invalidate();}
    void setBrainState(String s){brainState=s;invalidate();}
    void setVoiceState(int s){state=s;invalidate();}
    void setLevel(float v){volume=v;invalidate();}
    private void fill(int c){p.reset();p.setAntiAlias(true);p.setFilterBitmap(true);p.setColor(c);}
    private void stroke(int c,float w){fill(c);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(w);p.setStrokeCap(Paint.Cap.ROUND);}
    private void drawCamera(Canvas c){
        int vision=FloatingVisionService.state();
        int color=vision==FloatingVisionService.FRONT||vision==FloatingVisionService.REAR?0xff64f2a2:vision==FloatingVisionService.STARTING?0xffffd36c:0xff8995a0;
        // Exactly one indicator; green only after a real camera frame.
        fill(0xff071019);c.drawCircle(22,22,8,p);
        stroke(color,1.15f);
        if(vision==FloatingVisionService.FRONT){c.drawRoundRect(16,16,28,28,2,2,p);c.drawLine(20,21,20,22,p);c.drawLine(24,21,24,22,p);c.drawArc(19,22,25,26,10,160,false,p);return;}
        Path camera=new Path();camera.moveTo(16,19);camera.lineTo(19,19);camera.lineTo(20.2f,17);camera.lineTo(23.8f,17);camera.lineTo(25,19);camera.lineTo(28,19);camera.lineTo(28,27);camera.lineTo(16,27);camera.close();c.drawPath(camera,p);
        c.drawCircle(22,23,2.2f,p);
        if(vision==FloatingVisionService.OFF){stroke(0xff071019,3);c.drawLine(15,15,29,29,p);stroke(color,1.3f);c.drawLine(15,15,29,29,p);}
    }
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);long now=SystemClock.uptimeMillis();float t=(now%60000)/1000f;
        if(now>blinkAt+180)blinkAt=now+2500+(long)(Math.random()*3500);
        boolean resting=BrainFaceState.resting(brainState),unknown=BrainFaceState.UNKNOWN.equals(brainState);
        boolean blink=!resting&&!unknown&&now>=blinkAt&&now<blinkAt+180;
        int cyan=0xff65e7ff;
        if(image!=null&&!image.isRecycled()){int sample=image.getPixel(77,110);if(Color.red(sample)+Color.green(sample)+Color.blue(sample)>140)cyan=sample;}
        int rim=state==CompanionVoice.ERROR?0xffffa76b:state==CompanionVoice.THINKING?0xffb29aff:(FloatingVisionService.curious()||BodyRuntime.curious())?0xffffd36c:cyan;
        c.save();c.scale(getWidth()/100f,getHeight()/100f);
        fill(0xff040910);p.setShadowLayer(4,0,2,rim);c.drawRoundRect(shell,22,22,p);p.clearShadowLayer();
        fill(0xff101b26);p.setShader(new LinearGradient(6,6,94,94,new int[]{0xff536b76,0xff090e17,0xff020508,0xff274a59},null,Shader.TileMode.CLAMP));c.drawRoundRect(shell,22,22,p);
        fill(0xff040910);c.drawRoundRect(inner,18,18,p);
        c.save();path.reset();path.addRoundRect(inner,18,18,Path.Direction.CW);c.clipPath(path);
        if(image!=null&&!image.isRecycled()){fill(Color.WHITE);c.drawBitmap(image,null,art,p);}else{
            if(unknown){for(int j=0;j<3;j++){fill(0xff657783);c.drawCircle(44+j*6,50,2,p);}}
            else if(resting){stroke(cyan,2);for(float x:new float[]{34.8f,65.2f})c.drawArc(x-5,40,x+5,48,0,180,false,p);stroke(cyan,1.5f);c.drawLine(47,62,53,62,p);}
            else{fill(cyan);c.drawRoundRect(31,36,39,53,4,4,p);c.drawRoundRect(61,36,69,53,4,4,p);stroke(cyan,1.5f);c.drawArc(45,53,55,63,10,160,false,p);}
        }
        if(blink&&state!=CompanionVoice.TALKING){for(float x:new float[]{34.8f,65.2f}){fill(0xff040910);c.drawRect(x-10,30,x+10,55,p);stroke(cyan,2);c.drawArc(x-5,40,x+5,48,0,180,false,p);}}
        if(!resting&&!unknown&&state==CompanionVoice.TALKING){
            float v=2+(float)Math.abs(Math.sin(t*11))*6;fill(0xff040910);c.drawRect(39,53,61,71,p);fill(cyan);c.drawOval(44,60-v,56,60+v,p);fill(0xffff93aa);c.drawOval(47,60,53,60+v*.7f,p);
        }else if(!resting&&!unknown&&state==CompanionVoice.THINKING){fill(0xff040910);c.drawRect(39,53,61,68,p);for(int j=0;j<3;j++){fill(Color.argb(110+(int)(140*(.5+.5*Math.sin(t*5-j))),178,154,255));c.drawCircle(44+j*6,60,1.8f,p);}}
        if(!resting&&!unknown&&(state==CompanionVoice.READY||state==CompanionVoice.HEARING)){float a=state==CompanionVoice.HEARING?volume:.1f;for(int j=0;j<3;j++){float len=3+j*2+a*10;stroke(cyan,1.4f);c.drawLine(19+j*3,64-len/2,19+j*3,64+len/2,p);c.drawLine(81-j*3,64-len/2,81-j*3,64+len/2,p);}}
        fill(0x60ffffff);p.setShader(new LinearGradient(13,13,36,34,0x88ffffff,0x00ffffff,Shader.TileMode.CLAMP));path.reset();path.moveTo(12,34);path.quadTo(10,11,35,11);path.lineTo(52,11);path.quadTo(23,15,12,34);c.drawPath(path,p);c.restore();
        stroke(rim,1.3f);c.drawRoundRect(shell,22,22,p);
        drawCamera(c);
        int status=state==CompanionVoice.READY||state==CompanionVoice.HEARING?0xff64f2a2:state==CompanionVoice.ERROR?0xffffa76b:state==CompanionVoice.THINKING?0xffb29aff:state==CompanionVoice.TALKING?cyan:state==CompanionVoice.ARMED?0xffffd36c:0xff8995a0;
        fill(0xff071019);c.drawCircle(78,22,6,p);fill(status);c.drawCircle(78,22,3.1f,p);
        if(state==CompanionVoice.OFF||state==CompanionVoice.ERROR){stroke(0xff071019,1.3f);c.drawLine(75,19,81,25,p);}
        c.restore();if(isAttachedToWindow()&&getWindowVisibility()==VISIBLE)postInvalidateDelayed(state==CompanionVoice.TALKING||state==CompanionVoice.HEARING?33:80);
    }
}
