package com.archmoba.robotruntime;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** Data-only policy, supplied by the project channel. No built-in minimum password length. */
final class BackupPassword {
    static final int MAX_INPUT=1024;
    static final int MAX_BYTES=2048;
    final long revision;
    private final int exportMinimum,importMinimum;
    private BackupPassword(long rev,int exportMin,int importMin){
        revision=rev;exportMinimum=exportMin;importMinimum=importMin;
    }
    static BackupPassword parse(byte[] bytes)throws IOException{
        if(bytes==null||bytes.length==0||bytes.length>MAX_BYTES)throw new IOException("Política de respaldo inválida");
        for(byte b:bytes)if((b&255)>127)throw new IOException("Política no ASCII");
        Map<String,String> data=new HashMap<>();
        for(String raw:new String(bytes,StandardCharsets.US_ASCII).split("\\r?\\n")){
            String line=raw.trim();
            if(line.isEmpty()||line.startsWith("#"))continue;
            int at=line.indexOf('=');
            if(at<1)throw new IOException("Formato de política inválido");
            String key=line.substring(0,at).trim(),value=line.substring(at+1).trim();
            if(!key.matches("schema|revision|exportMinLength|importMinLength")||!value.matches("[1-9][0-9]{0,14}")||data.put(key,value)!=null)throw new IOException("Campo de política inválido");
        }
        try{
            if(data.size()!=4||!"1".equals(data.get("schema")))throw new IOException("Esquema de política incompatible");
            long rev=Long.parseLong(data.get("revision"));
            int exp=Integer.parseInt(data.get("exportMinLength")),imp=Integer.parseInt(data.get("importMinLength"));
            if(exp<1||exp>MAX_INPUT||imp<1||imp>exp)throw new IOException("Límites de política inválidos");
            return new BackupPassword(rev,exp,imp);
        }catch(NumberFormatException ex){throw new IOException("Valores de política inválidos",ex);}
    }
    int minimum(boolean export){return export?exportMinimum:importMinimum;}
    boolean valid(char[] password,boolean export){return password!=null&&password.length>=minimum(export)&&password.length<=MAX_INPUT;}
    void require(char[] password,boolean export)throws IOException{
        if(!valid(password,export))throw new IOException("Contraseña fuera de los límites de la política");
    }
    boolean same(BackupPassword other){
        return other!=null&&revision==other.revision&&exportMinimum==other.exportMinimum&&importMinimum==other.importMinimum;
    }
    static BackupPassword select(BackupPassword cached,BackupPassword incoming)throws IOException{
        if(incoming==null)throw new IOException("No hay política válida");
        if(cached!=null&&(incoming.revision<cached.revision||(incoming.revision==cached.revision&&!incoming.same(cached))))throw new IOException("Revisión anterior o modificada sin incrementar revisión");
        return incoming;
    }
}
