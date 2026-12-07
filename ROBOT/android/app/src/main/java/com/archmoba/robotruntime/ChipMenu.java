package com.archmoba.robotruntime;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import java.util.function.Consumer;

final class ChipMenu {
    static int dp(Context c,float v){return Math.round(v*c.getResources().getDisplayMetrics().density);}
    static GradientDrawable background(int fill,int edge,float radius,Context c){
        GradientDrawable d=new GradientDrawable();d.setColor(fill);d.setCornerRadius(dp(c,radius));d.setStroke(dp(c,1),edge);return d;
    }
    static void icon(Canvas canvas,float cx,float cy,float size,int tint){
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setColor(tint);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(size*.065f);p.setStrokeCap(Paint.Cap.ROUND);
        float r=size*.28f;canvas.drawRoundRect(cx-r,cy-r,cx+r,cy+r,size*.08f,size*.08f,p);
        canvas.drawRoundRect(cx-r*.48f,cy-r*.48f,cx+r*.48f,cy+r*.48f,size*.04f,size*.04f,p);
        for(int i=-1;i<=1;i++){float f=i*r*.62f;canvas.drawLine(cx+f,cy-r,cx+f,cy-r-size*.13f,p);canvas.drawLine(cx+f,cy+r,cx+f,cy+r+size*.13f,p);canvas.drawLine(cx-r,cy+f,cx-r-size*.13f,cy+f,p);canvas.drawLine(cx+r,cy+f,cx+r+size*.13f,cy+f,p);}
    }
    static final class Chip extends View {
        Chip(Context c){super(c);setContentDescription("Menú de conciencia");setClickable(true);setBackground(background(0xff07131e,0xff65e7ff,15,c));}
        @Override protected void onDraw(Canvas c){super.onDraw(c);icon(c,getWidth()/2f,getHeight()/2f,Math.min(getWidth(),getHeight())*.72f,0xff65e7ff);}
    }
    static LinearLayout panel(Context c,Consumer<String> action){
        LinearLayout l=new LinearLayout(c);l.setOrientation(LinearLayout.VERTICAL);int pad=dp(c,14);l.setPadding(pad,pad,pad,pad);
        l.setBackground(background(0xff0b1622,0xff65e7ff,18,c));
        TextView title=new TextView(c);title.setText("CONCIENCIA");title.setTextSize(18);title.setTextColor(0xff82efff);title.setTypeface(null,Typeface.BOLD);l.addView(title);
        TextView sub=new TextView(c);sub.setText("Identidad · memoria · aprendizaje");sub.setTextSize(12);sub.setTextColor(0xffa8b9c8);l.addView(sub);
        item(c,l,"Exportar conciencia","Guardar respaldo cifrado","export",action);
        item(c,l,"Importar conciencia","Restaurar desde un archivo","import",action);
        item(c,l,"Audición autónoma","Permiso, estado o desactivar","voice",action);
        item(c,l,"Visión autónoma","Permiso, estado o desactivar","vision",action);
        item(c,l,"Capacidades automáticas","Activas por defecto · excepciones y programa","body",action);
        item(c,l,"Diagnóstico","Estado de sensores y programa","diagnostics",action);
        return l;
    }
    private static void item(Context c,LinearLayout l,String title,String sub,String key,Consumer<String> action){
        LinearLayout r=new LinearLayout(c);r.setOrientation(LinearLayout.VERTICAL);int pad=dp(c,11);r.setPadding(pad,pad,pad,pad);r.setBackground(background(0xff112536,0xff28495a,11,c));r.setClickable(true);r.setFocusable(true);
        TextView t=new TextView(c);t.setText(title);t.setTextColor(0xffedfbff);t.setTextSize(14);t.setTypeface(null,Typeface.BOLD);r.addView(t);
        TextView s=new TextView(c);s.setText(sub);s.setTextColor(0xffa8b9c8);s.setTextSize(11);r.addView(s);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(c,8);l.addView(r,p);r.setOnClickListener(v->action.accept(key));
    }
}
