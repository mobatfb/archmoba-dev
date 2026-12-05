package com.archmoba.robotruntime;

import android.Manifest;
import android.app.*;
import android.os.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.*;
import android.hardware.*;
import android.hardware.camera2.*;
import android.hardware.usb.*;
import android.media.*;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.util.Base64;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

public final class MainActivity extends Activity {
    private static final String ORIGIN="https://robot.local", PAGE=ORIGIN+"/brain.html";
    private static final int MEDIA=41,PICK=42,EXPORT=43,RESTORE=44,PACKAGE=45;
    private static final int BACKUP_MAX=PersonalStore.LIMIT+64;
    private ReleaseStore store; private PersonalStore personal; private PeerNetwork network;
    private volatile ReleaseStore.Bundle active; private volatile String updateStatus="En espera";
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final AtomicBoolean updating=new AtomicBoolean();
    private WebView web; private PermissionRequest mediaRequest;
    private char[] pendingPassword; private boolean visible=false; private int epoch=0;
    private String initializationError="";
    @Override public void onCreate(Bundle state){
        super.onCreate(state);getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        try{
            store=new ReleaseStore(this);personal=new PersonalStore(this);
            network=new PeerNetwork(this,()->{ReleaseStore.Bundle b=store.current();return store.prefs.getBoolean("pending",false)?null:b;},()->{if(active==null)requestUpdate(true);});
            active=store.start();
            if(active!=null)openBrain(active);else{recoveryScreen("Buscando el cerebro inicial firmado...");requestUpdate(true);}
        }catch(Exception e){initializationError=message(e);recoveryScreen("No se pudo abrir el almacenamiento: "+initializationError);}
    }
    private static String message(Throwable e){return e.getMessage()==null?e.getClass().getSimpleName():e.getMessage();}
    private void toast(String s){ui.post(()->Toast.makeText(this,s,Toast.LENGTH_LONG).show());}
    private JSONObject obj(Object... items){JSONObject o=new JSONObject();try{for(int i=0;i<items.length;i+=2)o.put(String.valueOf(items[i]),items[i+1]);}catch(Exception ignored){}return o;}
    private void event(JSONObject e){ui.post(()->{if(web!=null)web.evaluateJavascript("window.robotEvent&&window.robotEvent("+JSONObject.quote(e.toString())+")",null);});}
    private void publish(String s){updateStatus=s;event(obj("type","update","message",s));}
    private void disposeWeb(){if(mediaRequest!=null){try{mediaRequest.deny();}catch(Exception ignored){}mediaRequest=null;}if(web!=null){WebView old=web;web=null;old.removeJavascriptInterface("RobotHost");old.stopLoading();old.destroy();}}
    private void recoveryScreen(String message){
        disposeWeb();epoch++;LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);l.setPadding(28,52,28,28);l.setBackgroundColor(Color.rgb(6,15,23));ScrollView s=new ScrollView(this);s.addView(l);
        TextView t=new TextView(this);t.setText("ROBOT · Recuperación\n\n"+message);t.setTextColor(0xffa7dfe9);t.setTextSize(18);l.addView(t);
        if(store!=null&&personal!=null){
            button(l,"Buscar cerebro firmado",()->requestUpdate(true));
            button(l,"Configurar fuente HTTPS",()->sourceDialog(""));
            button(l,"Importar paquete firmado",()->choosePackage());
            button(l,"Comunidad local",()->communityDialog());
            button(l,"Importar identidad cifrada",()->passwordDialog(false));
            if(active!=null)button(l,"Regresar al cerebro",()->openBrain(active));
        }
        setContentView(s);
    }
    private void button(LinearLayout p,String name,Runnable r){Button b=new Button(this);b.setText(name);b.setOnClickListener(v->r.run());p.addView(b);}
    private void openBrain(ReleaseStore.Bundle b){
        if(isFinishing()||isDestroyed())return;
        disposeWeb();int token=++epoch;active=b;
        WebView w=new WebView(this);web=w;WebSettings ws=w.getSettings();ws.setJavaScriptEnabled(true);ws.setDomStorageEnabled(false);ws.setAllowFileAccess(false);ws.setAllowContentAccess(false);ws.setJavaScriptCanOpenWindowsAutomatically(false);ws.setSupportMultipleWindows(false);ws.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);ws.setMediaPlaybackRequiresUserGesture(true);ws.setCacheMode(WebSettings.LOAD_NO_CACHE);ws.setBuiltInZoomControls(false);w.setBackgroundColor(Color.rgb(4,9,16));WebView.setWebContentsDebuggingEnabled(false);
        w.addJavascriptInterface(new Bridge(token),"RobotHost");
        w.setWebViewClient(new WebViewClient(){
            @Override public WebResourceResponse shouldInterceptRequest(WebView view,WebResourceRequest request){
                if("GET".equals(request.getMethod())&&PAGE.equals(request.getUrl().toString()))return new WebResourceResponse("text/html","UTF-8",new ByteArrayInputStream(b.html));
                return new WebResourceResponse("text/plain","UTF-8",403,"Blocked",Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest request){return !PAGE.equals(request.getUrl().toString());}
            @Override public boolean onRenderProcessGone(WebView view,RenderProcessGoneDetail detail){ui.post(()->{if(token==epoch)failedBoot("El motor gráfico se cerró");});return true;}
        });
        w.setWebChromeClient(new WebChromeClient(){
            @Override public void onPermissionRequest(PermissionRequest request){ui.post(()->askMedia(request,token));}
            @Override public void onPermissionRequestCanceled(PermissionRequest request){ui.post(()->{if(mediaRequest==request)mediaRequest=null;});}
            @Override public boolean onJsAlert(WebView v,String url,String text,JsResult result){new AlertDialog.Builder(MainActivity.this).setMessage(text).setPositiveButton("Aceptar",(d,i)->result.confirm()).setOnCancelListener(d->result.cancel()).show();return true;}
        });
        setContentView(w);w.loadUrl(PAGE);
        ui.postDelayed(()->{if(token==epoch&&store.prefs.getBoolean("pending",false))failedBoot("El cerebro no confirmó el inicio");},18000);
    }
    private void failedBoot(String reason){
        ReleaseStore.Bundle previous=store.prefs.getBoolean("pending",false)?store.rollback():null;
        active=previous;if(previous!=null){publish("Restaurada versión anterior");openBrain(previous);}else{recoveryScreen(reason);publish(reason);}
    }
    private void askMedia(PermissionRequest request,int token){
        Uri u=request.getOrigin();if(token!=epoch||!visible||!ORIGIN.equals(u.getScheme()+"://"+u.getHost())||mediaRequest!=null){request.deny();return;}
        List<String> need=new ArrayList<>();for(String resource:request.getResources()){
            String p;if(PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(resource))p=Manifest.permission.CAMERA;else if(PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(resource))p=Manifest.permission.RECORD_AUDIO;else{request.deny();return;}
            if(checkSelfPermission(p)!=PackageManager.PERMISSION_GRANTED&&!need.contains(p))need.add(p);
        }
        if(need.isEmpty()){request.grant(request.getResources());return;}
        mediaRequest=request;requestPermissions(need.toArray(new String[0]),MEDIA);
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants){
        super.onRequestPermissionsResult(request,permissions,grants);
        if(request==MEDIA&&mediaRequest!=null){PermissionRequest p=mediaRequest;mediaRequest=null;boolean allowed=visible&&grants.length>0;for(int g:grants)allowed&=g==PackageManager.PERMISSION_GRANTED;if(allowed)p.grant(p.getResources());else p.deny();}
    }
    private void requestUpdate(boolean bootstrap){
        if(store==null||!updating.compareAndSet(false,true))return;
        publish("Consultando fuentes y pares autorizados...");
        worker.execute(()->{
            ReleaseStore.Bundle best=null;String failure="No se encontraron fuentes verificadas";boolean onlineSuccess=false;
            try{
                List<String> sources=store.sources();int tried=0;
                for(String source:sources){if(tried++>=8)break;try{ReleaseStore.Bundle b=store.fromSource(source);onlineSuccess=true;store.learnSources(b.meta);if(best==null||b.sequence>best.sequence)best=b;}catch(Exception ex){failure=message(ex);}}
                if(network!=null&&network.running){for(ReleaseStore.Bundle b:network.candidates(store)){store.learnSources(b.meta);if(best==null||b.sequence>best.sequence)best=b;}}
                if(best!=null){ReleaseStore.Bundle chosen=best;boolean installed=store.install(chosen,bootstrap);
                    if(installed){publish("Cerebro verificado "+chosen.version);ui.post(()->{active=chosen;openBrain(chosen);});}
                    else{publish("Sin versión nueva compatible");if(active==null){ReleaseStore.Bundle cached=store.current();if(cached!=null)ui.post(()->openBrain(cached));else ui.post(()->recoveryScreen("Versión ya rechazada; importa un paquete válido o una revisión superior."));}}
                }else{String msg="Fuentes no disponibles: "+failure;publish(msg);if(active==null)ui.post(()->recoveryScreen(msg));}
            }catch(Exception e){publish("Actualización rechazada: "+message(e));if(active==null)ui.post(()->recoveryScreen("Actualización rechazada: "+message(e)));}
            finally{updating.set(false);}
        });
    }
    private void sourceDialog(String initial){
        EditText input=new EditText(this);input.setSingleLine(true);input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);input.setText(initial);
        new AlertDialog.Builder(this).setTitle("Fuente del cerebro").setMessage("URL HTTPS de manifiesto. Solo se ejecutará un paquete con la firma del proyecto.").setView(input).setPositiveButton("Verificar",(d,i)->{String url=input.getText().toString().trim();worker.execute(()->{try{ReleaseStore.Bundle b=store.fromSource(url);store.addSource(url);store.learnSources(b.meta);publish("Fuente verificada");requestUpdate(active==null);}catch(Exception e){toast("Fuente rechazada: "+message(e));}});}).setNegativeButton("Cancelar",null).show();
    }
    private void communityDialog(){
        boolean on=network.running;new AlertDialog.Builder(this).setTitle("Comunidad local").setMessage(on?"La comunidad está activa. Solo se sirven paquetes firmados, no memorias.":"Permite descubrir robots en esta red local y recibir/servir el cerebro firmado. Usa únicamente una red de confianza. No envía recuerdos ni identidad.").setPositiveButton(on?"Desactivar":"Activar",(d,i)->{if(on){network.stop();publish("Comunidad desactivada");}else try{network.start();publish("Comunidad local activa");if(active==null)requestUpdate(true);}catch(Exception e){toast(message(e));}}).setNegativeButton("Cancelar",null).show();
    }
    private void choosePackage(){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("*/*");startActivityForResult(i,PACKAGE);}
    private void chooseFile(String mime){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("image/*".equals(mime)?"image/*":"*/*");startActivityForResult(i,PICK);}
    private void passwordDialog(boolean export){
        if(export&&"null".equals(personal.identity())){toast("Todavía no existe identidad");return;}if(!export&&!"null".equals(personal.identity())){toast("Importa únicamente en una instalación sin identidad");return;}
        EditText e=new EditText(this);e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        new AlertDialog.Builder(this).setTitle(export?"Cifrar respaldo":"Descifrar respaldo").setMessage("Contraseña de al menos 12 caracteres. No se conserva ni se envía.").setView(e).setNegativeButton("Cancelar",null).setPositiveButton("Continuar",(d,j)->{
            char[] p=e.getText().toString().toCharArray();e.setText("");if(p.length<12){Arrays.fill(p,'\0');toast("Contraseña demasiado corta");return;}
            if(pendingPassword!=null)Arrays.fill(pendingPassword,'\0');pendingPassword=p;
            Intent in=new Intent(export?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT);in.addCategory(Intent.CATEGORY_OPENABLE);in.setType("application/octet-stream");if(export)in.putExtra(Intent.EXTRA_TITLE,"robot.brain.enc");startActivityForResult(in,export?EXPORT:RESTORE);
        }).show();
    }
    @Override protected void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);
        char[] pwd=null;if(code==EXPORT||code==RESTORE){pwd=pendingPassword;pendingPassword=null;}
        if(result!=RESULT_OK||data==null||data.getData()==null){if(pwd!=null)Arrays.fill(pwd,'\0');return;}
        Uri uri=data.getData();final char[] password=pwd;
        worker.execute(()->{try{
            if(code==PICK){handleFile(uri);}
            else if(code==EXPORT&&password!=null){byte[] bytes=personal.export(password);try(OutputStream out=getContentResolver().openOutputStream(uri,"wt")){if(out==null)throw new IOException("Sin destino");out.write(bytes);}toast("Respaldo cifrado guardado");}
            else if(code==RESTORE&&password!=null){byte[] bytes=ReleaseStore.read(getContentResolver().openInputStream(uri),BACKUP_MAX);personal.restore(bytes,password);toast("Identidad restaurada");event(obj("type","restored"));}
            else if(code==PACKAGE){byte[] raw=ReleaseStore.read(getContentResolver().openInputStream(uri),12*1024*1024);JSONObject pack=new JSONObject(new String(raw,StandardCharsets.UTF_8));byte[] m=Base64.decode(pack.getString("manifest"),Base64.DEFAULT);byte[] h=Base64.decode(pack.getString("brain"),Base64.DEFAULT);ReleaseStore.Bundle b=store.verify(m,h);if(store.install(b,true)){ui.post(()->openBrain(b));}else toast("Paquete anterior o ya instalado");}
        }catch(Exception e){toast(message(e));event(obj("type","file","error",message(e)));}finally{if(password!=null)Arrays.fill(password,'\0');}});
    }
    private void handleFile(Uri uri)throws Exception{
        String name="archivo";try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst())name=c.getString(0);}if(name==null)name="archivo";if(name.length()>240)name=name.substring(0,240);
        String mime=getContentResolver().getType(uri);if(mime==null)mime="application/octet-stream";byte[] data=ReleaseStore.read(getContentResolver().openInputStream(uri),8*1024*1024);
        if(Arrays.asList("image/jpeg","image/png","image/webp","image/gif").contains(mime)){
            BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(data,0,data.length,opts);if(opts.outWidth<1||opts.outHeight<1)throw new IOException("Imagen inválida");opts.inJustDecodeBounds=false;opts.inSampleSize=1;while(Math.max(opts.outWidth,opts.outHeight)/opts.inSampleSize>1024)opts.inSampleSize*=2;Bitmap b=BitmapFactory.decodeByteArray(data,0,data.length,opts);if(b==null)throw new IOException("Imagen inválida");ByteArrayOutputStream out=new ByteArrayOutputStream();b.compress(Bitmap.CompressFormat.PNG,100,out);b.recycle();byte[] png=out.toByteArray();if(png.length>4*1024*1024)throw new IOException("Imagen demasiado grande");
            personal.index(name,mime,"");event(obj("type","file","name",name,"mime","image/png","data",Base64.encodeToString(png,Base64.NO_WRAP)));
        }else{String text=mime.startsWith("text/")?new String(data,0,Math.min(data.length,64000),StandardCharsets.UTF_8):"";personal.index(name,mime,text);event(obj("type","file","name",name,"mime",mime));}
    }
    private JSONObject hardware(){
        JSONArray cams=new JSONArray(),usb=new JSONArray(),sensors=new JSONArray(),audio=new JSONArray();
        try{CameraManager m=(CameraManager)getSystemService(CAMERA_SERVICE);for(String id:m.getCameraIdList()){CameraCharacteristics c=m.getCameraCharacteristics(id);cams.put(obj("id",id,"facing",c.get(CameraCharacteristics.LENS_FACING)));}}catch(Exception ignored){}
        try{UsbManager m=(UsbManager)getSystemService(USB_SERVICE);for(UsbDevice d:m.getDeviceList().values()){JSONArray interfaces=new JSONArray();for(int i=0;i<d.getInterfaceCount();i++){UsbInterface f=d.getInterface(i);interfaces.put(obj("class",f.getInterfaceClass(),"subclass",f.getInterfaceSubclass(),"protocol",f.getInterfaceProtocol()));}usb.put(obj("vendor",d.getVendorId(),"product",d.getProductId(),"interfaces",interfaces,"permission",m.hasPermission(d)));}}catch(Exception ignored){}
        try{SensorManager m=(SensorManager)getSystemService(SENSOR_SERVICE);for(Sensor s:m.getSensorList(Sensor.TYPE_ALL))sensors.put(obj("name",s.getName(),"type",s.getStringType()));}catch(Exception ignored){}
        try{AudioManager m=(AudioManager)getSystemService(AUDIO_SERVICE);for(AudioDeviceInfo d:m.getDevices(AudioManager.GET_DEVICES_ALL))audio.put(obj("id",d.getId(),"name",String.valueOf(d.getProductName()),"type",d.getType(),"input",d.isSource(),"output",d.isSink()));}catch(Exception ignored){}
        return obj("cameras",cams,"usb",usb,"sensors",sensors,"audio",audio,"sources",new JSONArray(store.sources()));
    }
    private int battery(){Intent i=registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));if(i==null)return -1;int n=i.getIntExtra(BatteryManager.EXTRA_LEVEL,-1),s=i.getIntExtra(BatteryManager.EXTRA_SCALE,100);return s>0?n*100/s:-1;}
    private int temperature(){Intent i=registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));return i==null?-1:i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,-1);}
    private final class Bridge{
        final int token;Bridge(int t){token=t;}boolean valid(){return token==epoch&&active!=null;}
        @JavascriptInterface public String info(){if(!valid())return "{}";ReleaseStore.Bundle b=active;return obj("runtime","1.0.0","version",b.version,"sequence",b.sequence,"battery",battery(),"temperatureTenthsC",temperature(),"memoryCount",personal.count(),"hardware",hardware(),"peers",network.snapshot(),"updateStatus",updateStatus).toString();}
        @JavascriptInterface public String identity(){return valid()?personal.identity():"null";}
        @JavascriptInterface public String birth(String n){try{return valid()?personal.birth(n):"null";}catch(Exception e){return "null";}}
        @JavascriptInterface public String remember(String j){try{return valid()?personal.remember(j):"{\"ok\":false}";}catch(Exception e){return obj("ok",false,"error",message(e)).toString();}}
        @JavascriptInterface public String searchMemory(String q){try{return valid()?personal.search(q):"[]";}catch(Exception e){return "[]";}}
        @JavascriptInterface public String searchFiles(String q){try{return valid()?personal.searchFiles(q):"[]";}catch(Exception e){return "[]";}}
        @JavascriptInterface public void healthy(){if(valid())store.healthy(active.sequence);}
        @JavascriptInterface public void requestUpdate(){if(valid())MainActivity.this.requestUpdate(false);}
        @JavascriptInterface public void addSource(String s){ui.post(()->{if(valid())sourceDialog(s);});}
        @JavascriptInterface public void recovery(){ui.post(()->{if(valid())recoveryScreen("Configuración y recuperación");});}
        @JavascriptInterface public void community(){ui.post(()->{if(valid())communityDialog();});}
        @JavascriptInterface public void pickFile(String mime){ui.post(()->{if(valid())chooseFile(mime);});}
        @JavascriptInterface public void backup(){ui.post(()->{if(valid())passwordDialog(true);});}
        @JavascriptInterface public void restore(){ui.post(()->{if(valid())passwordDialog(false);});}
    }
    @Override protected void onResume(){super.onResume();visible=true;if(web!=null)web.onResume();}
    @Override protected void onPause(){visible=false;if(web!=null){web.evaluateJavascript("if(typeof stopVision==='function')stopVision();if(typeof stopMic==='function')stopMic();",null);web.onPause();}super.onPause();}
    @Override public void onBackPressed(){if(web!=null){new AlertDialog.Builder(this).setTitle("Robot").setItems(new String[]{"Regresar al rostro","Recuperación","Cerrar aplicación"},(d,i)->{if(i==0)web.evaluateJavascript("document.getElementById('panel').hidden=true",null);if(i==1)recoveryScreen("Configuración y recuperación");if(i==2)finish();}).show();}else if(active!=null)openBrain(active);else super.onBackPressed();}
    @Override protected void onDestroy(){epoch++;disposeWeb();if(network!=null)network.close();worker.shutdownNow();if(pendingPassword!=null)Arrays.fill(pendingPassword,'\0');super.onDestroy();}
}
