package com.archmoba.robotruntime;
import android.content.*;
import android.graphics.*;
import android.graphics.pdf.PdfRenderer;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.*;
import org.xmlpull.v1.XmlPullParser;
import android.util.Xml;

/** Bounded metadata/text extraction from an explicit Android document picker selection. */
final class FileEngine {
    static JSONObject inspect(Context c,Uri uri,String mime)throws Exception{
        JSONObject out=new JSONObject().put("mime",mime);
        if(mime.startsWith("text/")||"application/json".equals(mime)||"application/xml".equals(mime)){
            try(InputStream in=c.getContentResolver().openInputStream(uri)){out.put("text",new String(prefix(in,64000),StandardCharsets.UTF_8));}
        }else if("application/pdf".equals(mime)){
            ParcelFileDescriptor fd=c.getContentResolver().openFileDescriptor(uri,"r");if(fd==null)throw new IOException("PDF");
            PdfRenderer pdf;try{pdf=new PdfRenderer(fd);}catch(Exception e){fd.close();throw e;}
            try(PdfRenderer owned=pdf){out.put("pages",owned.getPageCount());}
        }else if(mime.startsWith("audio/")||mime.startsWith("video/")){
            MediaMetadataRetriever r=new MediaMetadataRetriever();try{r.setDataSource(c,uri);out.put("durationMs",r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));out.put("width",r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));out.put("height",r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));out.put("title",r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE));}finally{r.release();}
        }else if(mime.contains("wordprocessingml")||mime.contains("spreadsheetml")||mime.contains("presentationml")){
            StringBuilder text=new StringBuilder();int entries=0;long expanded=0;
            try(ZipInputStream zip=new ZipInputStream(c.getContentResolver().openInputStream(uri))){
                ZipEntry e;byte[] buf=new byte[4096];while((e=zip.getNextEntry())!=null&&++entries<=128){
                    String name=e.getName();boolean wanted=name.equals("word/document.xml")||name.equals("xl/sharedStrings.xml")||name.matches("ppt/slides/slide[0-9]+\\.xml");
                    ByteArrayOutputStream data=new ByteArrayOutputStream();int n;long entry=0;
                    while((n=zip.read(buf))>0){entry+=n;expanded+=n;if(entry>4*1024*1024L||expanded>16*1024*1024L)throw new IOException("Documento comprimido excede límites");if(wanted)data.write(buf,0,n);}
                    if(wanted&&text.length()<64000){XmlPullParser parser=Xml.newPullParser();parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL,false);parser.setInput(new ByteArrayInputStream(data.toByteArray()),"UTF-8");int type;while((type=parser.next())!=XmlPullParser.END_DOCUMENT&&text.length()<64000){if(type==XmlPullParser.START_TAG&&"t".equals(parser.getName())){String value=parser.nextText();text.append(value,0,Math.min(value.length(),64000-text.length())).append(' ');}}}
                    zip.closeEntry();
                }
            }
            out.put("text",text.substring(0,Math.min(64000,text.length())));
        }
        return out;
    }
    private static byte[] prefix(InputStream in,int limit)throws IOException{if(in==null)throw new IOException("Archivo");ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[4096];while(out.size()<limit){int n=in.read(b,0,Math.min(b.length,limit-out.size()));if(n<0)break;if(n==0)break;out.write(b,0,n);}return out.toByteArray();}
}
