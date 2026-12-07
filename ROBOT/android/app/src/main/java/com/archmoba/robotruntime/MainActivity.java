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
import android.provider.Settings;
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
    private static final int MEDIA=41,PICK=42,EXPORT=43,RESTORE=44,PACKAGE=45,VOICE=46,VISION=47;
    private ReleaseStore store; private PersonalStore personal; private PeerNetwork network;
    private BackupPolicyStore backupPolicies; private BackupPassword pendingBackupPolicy; private boolean backupPolicyLoading=false;
    private volatile ReleaseStore.Bundle active; private volatile String updateStatus="En espera";
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final AtomicBoolean updating=new AtomicBoolean();
    private WebView web; private PermissionRequest mediaRequest;
    private char[] pendingPassword; private volatile boolean visible=false; private volatile int epoch=0;
    private String initializationError="";
    // Candidates are verified, bounded and held in native memory. JS receives opaque IDs.
    private static final class Candidate {
        final ReleaseStore.Bundle bundle;final long latency;final String source;
        Candidate(ReleaseStore.Bundle b,long l,String s){bundle=b;latency=l;source=s;}
    }
    private final Map<String,Candidate> candidates=new ConcurrentHashMap<>();
    private volatile int candidateEpoch=-1;
    private final Map<String,JSONObject> sourceHealth=new ConcurrentHashMap<>();
    private BodyRuntime body; private boolean bodyPermissionPending=false; private final Runnable bodyPermissionTask=this::maybeAutoBodyPermissions;
    private final Runnable discoveryTask=new Runnable(){@Override public void run(){if(!visible||isFinishing()||isDestroyed())return;if(body!=null&&hasWindowFocus()&&!bodyPermissionPending&&!overlayPromptOpen&&!visionPromptOpen&&!voicePromptOpen&&!visionPermissionPending&&!voicePermissionPending&&mediaRequest==null)body.discoverDevices(MainActivity.this);ui.postDelayed(this,5000);}}; private HardwareBroker hardwareBroker; private ShortcutPublisher shortcutPublisher;
    private long lastRelayPublish=0;private int renderFailures=0;private long lastRenderFailure=0;private final Runnable recoveryRetry=()->{if(visible&&!isFinishing()&&active==null&&store!=null&&personal!=null)requestUpdate(true);};
    private boolean overlayPromptOpen=false,overlaySettingsPending=false;
    private int pendingVoice=0,pendingVision=0;
    private boolean visionPromptOpen=false,visionPermissionPending=false,voicePromptOpen=false,voicePermissionPending=false;
    private PopupWindow chipPopup;
    @Override public void onCreate(Bundle state){
        super.onCreate(state);getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        try{
            store=new ReleaseStore(this);personal=PersonalStore.get(this);backupPolicies=new BackupPolicyStore(this,store);shortcutPublisher=new ShortcutPublisher(this);
            body=BodyRuntime.get(this);hardwareBroker=new HardwareBroker(this);network=new PeerNetwork(this,()->store.shareable(),()->store.publicHints(),()->{if(active==null)requestUpdate(true);else event(obj("type","peer"));});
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
            button(l,"Exportar conciencia",()->passwordDialog(true));
            button(l,"Importar conciencia",()->passwordDialog(false));
        }
        setContentView(s);ui.removeCallbacks(recoveryRetry);if(store!=null&&personal!=null&&active==null)ui.postDelayed(recoveryRetry,60000);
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
            @Override public void onPageFinished(WebView view,String url){if(token==epoch&&view==web&&PAGE.equals(url))installFaceStateObserver(view);}
            @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest request){return !PAGE.equals(request.getUrl().toString());}
            @Override public boolean onRenderProcessGone(WebView view,RenderProcessGoneDetail detail){ui.post(()->{if(token==epoch)failedBoot("El motor gráfico se cerró");});return true;}
        });
        w.setWebChromeClient(new WebChromeClient(){
            @Override public void onPermissionRequest(PermissionRequest request){ui.post(()->askMedia(request,token));}
            @Override public void onPermissionRequestCanceled(PermissionRequest request){ui.post(()->{if(mediaRequest==request)mediaRequest=null;});}
            @Override public boolean onJsConfirm(WebView v,String url,String text,JsResult result){new AlertDialog.Builder(MainActivity.this).setMessage(text).setPositiveButton("Aceptar",(d,i)->result.confirm()).setNegativeButton("Cancelar",(d,i)->result.cancel()).setOnCancelListener(d->result.cancel()).show();return true;}
            @Override public boolean onJsAlert(WebView v,String url,String text,JsResult result){new AlertDialog.Builder(MainActivity.this).setMessage(text).setPositiveButton("Aceptar",(d,i)->result.confirm()).setOnCancelListener(d->result.cancel()).show();return true;}
        });
        FrameLayout frame=new FrameLayout(this);frame.addView(w,new FrameLayout.LayoutParams(-1,-1));
        ChipMenu.Chip chip=new ChipMenu.Chip(this);FrameLayout.LayoutParams cp=new FrameLayout.LayoutParams(ChipMenu.dp(this,46),ChipMenu.dp(this,46),Gravity.BOTTOM|Gravity.RIGHT);
        cp.setMargins(0,0,ChipMenu.dp(this,16),ChipMenu.dp(this,16));frame.addView(chip,cp);chip.setOnClickListener(v->showChipMenu(chip));
        setContentView(frame);w.loadUrl(PAGE);
        ui.postDelayed(()->{if(token==epoch&&store.prefs.getBoolean("pending",false))failedBoot("El cerebro no confirmó el inicio");},18000);
    }
    private void installFaceStateObserver(WebView view){
        try{
            String script=new String(ReleaseStore.read(getAssets().open("face-state.js"),32*1024),StandardCharsets.UTF_8);
            view.evaluateJavascript(script,null);
            String visionScript=new String(ReleaseStore.read(getAssets().open("vision-state.js"),32*1024),StandardCharsets.UTF_8);
            view.evaluateJavascript(visionScript,null);
        }catch(Exception e){android.util.Log.w("RobotRuntime","Face-state observer unavailable",e);}
    }
    private void failedBoot(String reason){
        if(store==null)return;
        long now=SystemClock.elapsedRealtime();if(now-lastRenderFailure>60000)renderFailures=0;lastRenderFailure=now;renderFailures++;
        ReleaseStore.Bundle previous=store.prefs.getBoolean("pending",false)?store.rollback():null;
        if(previous==null&&renderFailures<=2)previous=store.current();
        if(previous==null&&renderFailures>2)previous=store.rollback();
        active=previous;if(previous!=null&&renderFailures<=3){publish("Recuperando cerebro firmado");final ReleaseStore.Bundle retry=previous;disposeWeb();ui.postDelayed(()->{if(!isFinishing()&&!isDestroyed())openBrain(retry);},1000);}else{active=null;recoveryScreen(reason);publish(reason);}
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
        if(request==73){bodyPermissionPending=false;if(body!=null)body.sync();return;}
        if(request==VISION){visionPermissionPending=false;boolean granted=grants.length>0;for(int g:grants)granted&=g==PackageManager.PERMISSION_GRANTED;if(!granted){pendingVision=0;FloatingVisionService.disable(this);toast("Visión no autorizada. Puedes activarla desde el menú.");return;}ui.post(this::startPendingVision);return;}
        if(request==VOICE){voicePermissionPending=false;boolean granted=grants.length>0;for(int g:grants)granted&=g==PackageManager.PERMISSION_GRANTED;if(!granted){pendingVoice=0;FloatingFaceService.disableAutoVoice(this);toast("Micrófono no autorizado");}else ui.post(this::startPendingVoice);return;}
        if(request==MEDIA&&mediaRequest!=null){PermissionRequest p=mediaRequest;mediaRequest=null;boolean allowed=visible&&grants.length>0;for(int g:grants)allowed&=g==PackageManager.PERMISSION_GRANTED;if(allowed){try{p.grant(p.getResources());}catch(Exception ignored){}}else p.deny();}
    }
    // ABI 2: brain chooses when to probe, orders known URLs, ranks opaque candidates and activates.
    private void probe(String ordered,boolean includePeers,int token){
        if(store==null||token!=epoch||!updating.compareAndSet(false,true))return;
        publish("Consultando fuentes autorizadas");
        worker.execute(()->{
            JSONArray result=new JSONArray();String failure="No hay fuentes disponibles";Map<String,Candidate> batch=new LinkedHashMap<>();
            try{
                Set<String> allowed=new LinkedHashSet<>(store.sources());LinkedHashSet<String> orderedSources=new LinkedHashSet<>();
                JSONArray req=new JSONArray(ordered);for(int i=0;i<Math.min(32,req.length());i++){String u=req.optString(i);if(allowed.contains(u))orderedSources.add(u);}orderedSources.addAll(allowed);
                int tried=0;for(String u:orderedSources){if(tried++>=8||token!=epoch)break;long start=android.os.SystemClock.elapsedRealtime();try{
                    ReleaseStore.Bundle b=store.fromSource(u);long elapsed=android.os.SystemClock.elapsedRealtime()-start;
                    store.offer(b);sourceHealth.put(u,obj("ok",true,"latency",elapsed,"sequence",b.sequence,"time",System.currentTimeMillis()));
                    registerCandidate(batch,b,elapsed,u);
                }catch(Exception e){failure=message(e);sourceHealth.put(u,obj("ok",false,"error",failure,"time",System.currentTimeMillis()));}}
                if(includePeers&&network.running&&token==epoch){long start=android.os.SystemClock.elapsedRealtime();for(ReleaseStore.Bundle b:network.candidates(store)){store.offer(b);registerCandidate(batch,b,android.os.SystemClock.elapsedRealtime()-start,"peer-local");}}
                if(token!=epoch)return;
                candidates.clear();candidates.putAll(batch);candidateEpoch=token;
                for(Map.Entry<String,Candidate> entry:batch.entrySet()){Candidate c=entry.getValue();result.put(obj("id",entry.getKey(),"version",c.bundle.version,"sequence",c.bundle.sequence,"latency",c.latency,"source",c.source));}
                updateStatus=result.length()>0?"Fuentes verificadas":"Sin fuentes disponibles: "+failure;
            }catch(Exception e){updateStatus="Sondeo fallido: "+message(e);}
            finally{updating.set(false);if(token==epoch)event(obj("type","candidates","candidates",result,"message",updateStatus));}
        });
    }
    private void registerCandidate(Map<String,Candidate> batch,ReleaseStore.Bundle b,long latency,String source)throws Exception{
        String id=b.sequence+":"+b.meta.getString("sha256");Candidate prior=batch.get(id);
        if(prior==null&&batch.size()>=8)return;
        if(prior==null||latency<prior.latency)batch.put(id,new Candidate(b,latency,source));
    }
    private void activate(String id,int token){
        if(token!=epoch||candidateEpoch!=token)return;
        Candidate c=candidates.get(id);if(c==null){publish("Candidato vencido: vuelve a buscar");return;}
        if(!updating.compareAndSet(false,true)){publish("Actualización ocupada: intenta nuevamente");return;}
        worker.execute(()->{try{if(token!=epoch)return;if(store.install(c.bundle,false)){candidates.clear();publish("Activando "+c.bundle.version);ui.post(()->openBrain(c.bundle));}else publish("Versión no instalable o ya instalada");}catch(Exception e){publish("Actualización rechazada: "+message(e));}finally{updating.set(false);}});
    }
    private void requestUpdate(boolean bootstrap){
        if(store==null||!updating.compareAndSet(false,true))return;
        publish("Consultando fuentes y pares autorizados...");
        worker.execute(()->{
            ReleaseStore.Bundle best=null;String failure="No se encontraron fuentes verificadas";boolean onlineSuccess=false;
            try{
                List<String> sources=store.sources();int tried=0;
                for(String source:sources){if(tried++>=8)break;try{ReleaseStore.Bundle b=store.fromSource(source);onlineSuccess=true;store.offer(b);if(best==null||b.sequence>best.sequence)best=b;}catch(Exception ex){failure=message(ex);}}
                if(network!=null&&network.running){for(ReleaseStore.Bundle b:network.candidates(store)){store.offer(b);if(best==null||b.sequence>best.sequence)best=b;}}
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
        new AlertDialog.Builder(this).setTitle("Fuente del cerebro").setMessage("URL HTTPS de manifiesto o paquete. Solo se ejecutará código firmado. Si la comunidad está activa, se comparte esta dirección pública sin parámetros con otros robots como sugerencia, no tus datos.").setView(input).setPositiveButton("Verificar",(d,i)->{String url=input.getText().toString().trim();worker.execute(()->{try{ReleaseStore.Bundle b=store.fromSource(url);store.addSource(url);store.offer(b);if(network.running)store.shareHint(url);publish("Fuente verificada");if(active==null)requestUpdate(true);else event(obj("type","peer"));}catch(Exception e){toast("Fuente rechazada: "+message(e));}});}).setNegativeButton("Cancelar",null).show();
    }
    private void communityDialog(){
        boolean on=network.running;new AlertDialog.Builder(this).setTitle("Comunidad local").setMessage(on?"La comunidad está activa. Solo se sirven paquetes firmados, no memorias.":"Permite descubrir robots en esta red local y recibir/servir el cerebro firmado. Usa únicamente una red de confianza. No envía recuerdos ni identidad.").setPositiveButton(on?"Desactivar":"Activar",(d,i)->{if(on){network.stop();publish("Comunidad desactivada");}else try{network.start();publish("Comunidad local activa");if(active==null)requestUpdate(true);else event(obj("type","peer"));}catch(Exception e){toast(message(e));}}).setNegativeButton("Cancelar",null).show();
    }
    private void hintDialog(){
        JSONArray hints=store.receivedHints();String[] urls=new String[hints.length()];for(int i=0;i<urls.length;i++)urls[i]=hints.optString(i);
        if(urls.length==0){toast("No hay fuentes sugeridas nuevas");return;}
        new AlertDialog.Builder(this).setTitle("Fuentes sugeridas, aún no autorizadas").setItems(urls,(d,i)->sourceDialog(urls[i])).setNegativeButton("Cerrar",null).show();
    }
    private void relayDialog(){
        EditText field=new EditText(this);field.setSingleLine(true);field.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);field.setText(store.relay());
        new AlertDialog.Builder(this).setTitle("Distribución opcional por internet").setMessage("Configura un relay HTTPS propio con /package.json. El robot podrá publicar solamente paquetes públicos firmados. El servidor verá tu IP; jamás se envían recuerdos o identidad. Vacío desactiva.").setView(field)
        .setPositiveButton("Autorizar",(d,i)->{String url=field.getText().toString().trim();try{store.setRelay(url);publish(url.isEmpty()?"Relay desactivado":"Relay autorizado");event(obj("type","peer"));}catch(Exception e){toast(message(e));}}).setNegativeButton("Cancelar",null).show();
    }
    private void publishRelay(int token){
        if(token!=epoch||store.relay().isEmpty()||!network.running)return;
        worker.execute(()->{if(token!=epoch||store.relay().isEmpty()||!network.running)return;long now=android.os.SystemClock.elapsedRealtime();if(lastRelayPublish!=0&&now-lastRelayPublish<300000)return;lastRelayPublish=now;
            try{store.publishRelay(store.shareable());event(obj("type","relay","ok",true));}catch(Exception e){event(obj("type","relay","ok",false,"message",message(e)));}});
    }
    private void choosePackage(){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("*/*");startActivityForResult(i,PACKAGE);}
    private void chooseFile(String mime){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("image/*".equals(mime)?"image/*":"*/*");startActivityForResult(i,PICK);}
    private void passwordDialog(boolean export){
        if(export&&"null".equals(personal.identity())){toast("Todavía no existe identidad");return;}if(!export&&!"null".equals(personal.identity())){new AlertDialog.Builder(this).setTitle("Conciencia protegida").setMessage("Ya existe una identidad. Exporta primero su conciencia y conserva el archivo y la contraseña. Para no sobrescribir recuerdos, la importación se permite únicamente en una instalación sin identidad.").setPositiveButton("Exportar conciencia",(d,i)->passwordDialog(true)).setNegativeButton("Cerrar",null).show();return;}
        if(backupPolicyLoading)return;
        backupPolicyLoading=true;
        worker.execute(()->{
            try{
                BackupPassword policy=backupPolicies.refresh();
                ui.post(()->{backupPolicyLoading=false;if(!isFinishing()&&!isDestroyed()&&visible)showPasswordDialog(export,policy);});
            }catch(Exception e){ui.post(()->{backupPolicyLoading=false;if(!isFinishing()&&!isDestroyed())toast(message(e));});}
        });
    }
    private void showPasswordDialog(boolean export,BackupPassword policy){
        EditText e=new EditText(this);e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(BackupPassword.MAX_INPUT)});
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(export?"Exportar conciencia":"Importar conciencia").setMessage("Contraseña de al menos "+policy.minimum(export)+" caracteres. No se conserva ni se envía.").setView(e).setNegativeButton("Cancelar",null).setPositiveButton("Continuar",null).create();
        dialog.setOnDismissListener(d->e.setText(""));
        dialog.setOnShowListener(d->dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v->{
            char[] p=new char[e.length()];e.getText().getChars(0,p.length,p,0);
            if(!policy.valid(p,export)){Arrays.fill(p,'\0');e.setError("Mínimo "+policy.minimum(export)+" caracteres");return;}
            if(pendingPassword!=null)Arrays.fill(pendingPassword,'\0');pendingPassword=p;pendingBackupPolicy=policy;
            Intent in=new Intent(export?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT);in.addCategory(Intent.CATEGORY_OPENABLE);in.setType("application/octet-stream");if(export)in.putExtra(Intent.EXTRA_TITLE,"robot.brain.enc");
            try{startActivityForResult(in,export?EXPORT:RESTORE);dialog.dismiss();}
            catch(RuntimeException ex){Arrays.fill(pendingPassword,'\0');pendingPassword=null;pendingBackupPolicy=null;toast(message(ex));}
        }));
        dialog.show();
    }
    @Override protected void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);
        char[] pwd=null;BackupPassword chosen=null;if(code==EXPORT||code==RESTORE){pwd=pendingPassword;pendingPassword=null;chosen=pendingBackupPolicy;pendingBackupPolicy=null;}
        if(result!=RESULT_OK||data==null||data.getData()==null){if(pwd!=null)Arrays.fill(pwd,'\0');return;}
        Uri uri=data.getData();final char[] password=pwd;final BackupPassword policy=chosen;
        worker.execute(()->{try{
            if(code==PICK){handleFile(uri);}
            else if(code==EXPORT&&password!=null){try(OutputStream out=getContentResolver().openOutputStream(uri,"wt")){if(out==null)throw new IOException("Sin destino");personal.exportTo(out,password,policy);}toast("Respaldo cifrado guardado");}
            else if(code==RESTORE&&password!=null){try(InputStream in=getContentResolver().openInputStream(uri)){if(in==null)throw new IOException("Sin origen");personal.restoreFrom(in,password,policy);}ui.post(()->{if(body!=null)body.memoryRestored();});toast("Identidad restaurada");if(web!=null)event(obj("type","restored"));else if(active!=null)ui.post(()->openBrain(active));}
            else if(code==PACKAGE){byte[] raw=ReleaseStore.read(getContentResolver().openInputStream(uri),12*1024*1024);JSONObject pack=new JSONObject(new String(raw,StandardCharsets.UTF_8));byte[] m=Base64.decode(pack.getString("manifest"),Base64.DEFAULT);byte[] h=Base64.decode(pack.getString("brain"),Base64.DEFAULT);ReleaseStore.Bundle b=store.verify(m,h);if(store.install(b,true)){ui.post(()->openBrain(b));}else toast("Paquete anterior o ya instalado");}
        }catch(Exception e){toast(message(e));event(obj("type","file","error",message(e)));}finally{if(password!=null)Arrays.fill(password,'\0');}});
    }
    private void handleFile(Uri uri)throws Exception{
        String name="archivo";try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst())name=c.getString(0);}if(name==null)name="archivo";if(name.length()>240)name=name.substring(0,240);
        String mime=getContentResolver().getType(uri);if(mime==null)mime="application/octet-stream";
        if(Arrays.asList("image/jpeg","image/png","image/webp","image/gif").contains(mime)){
            byte[] data=ReleaseStore.read(getContentResolver().openInputStream(uri),8*1024*1024);
            BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(data,0,data.length,opts);if(opts.outWidth<1||opts.outHeight<1)throw new IOException("Imagen inválida");opts.inJustDecodeBounds=false;opts.inSampleSize=1;while(Math.max(opts.outWidth,opts.outHeight)/opts.inSampleSize>1024)opts.inSampleSize*=2;Bitmap b=BitmapFactory.decodeByteArray(data,0,data.length,opts);if(b==null)throw new IOException("Imagen inválida");ByteArrayOutputStream out=new ByteArrayOutputStream();b.compress(Bitmap.CompressFormat.PNG,100,out);b.recycle();byte[] png=out.toByteArray();if(png.length>4*1024*1024)throw new IOException("Imagen demasiado grande");
            personal.index(name,mime,"");event(obj("type","file","name",name,"mime","image/png","data",Base64.encodeToString(png,Base64.NO_WRAP)));
        }else{JSONObject info=FileEngine.inspect(this,uri,mime);personal.index(name,mime,info.optString("text",""),info);event(obj("type","file","name",name,"mime",mime,"metadata",info));}
    }
    private JSONObject hardware(){
        JSONArray cams=new JSONArray(),usb=new JSONArray(),sensors=new JSONArray(),audio=new JSONArray();
        try{CameraManager m=(CameraManager)getSystemService(CAMERA_SERVICE);for(String id:m.getCameraIdList()){CameraCharacteristics c=m.getCameraCharacteristics(id);cams.put(obj("id",id,"facing",c.get(CameraCharacteristics.LENS_FACING)));}}catch(Exception ignored){}
        try{UsbManager m=(UsbManager)getSystemService(USB_SERVICE);for(UsbDevice d:m.getDeviceList().values()){JSONArray interfaces=new JSONArray();for(int i=0;i<d.getInterfaceCount();i++){UsbInterface f=d.getInterface(i);interfaces.put(obj("class",f.getInterfaceClass(),"subclass",f.getInterfaceSubclass(),"protocol",f.getInterfaceProtocol()));}usb.put(obj("vendor",d.getVendorId(),"product",d.getProductId(),"interfaces",interfaces,"permission",m.hasPermission(d)));}}catch(Exception ignored){}
        try{SensorManager m=(SensorManager)getSystemService(SENSOR_SERVICE);for(Sensor s:m.getSensorList(Sensor.TYPE_ALL))sensors.put(obj("name",s.getName(),"type",s.getStringType()));}catch(Exception ignored){}
        try{AudioManager m=(AudioManager)getSystemService(AUDIO_SERVICE);for(AudioDeviceInfo d:m.getDevices(AudioManager.GET_DEVICES_ALL))audio.put(obj("id",d.getId(),"name",String.valueOf(d.getProductName()),"type",d.getType(),"input",d.isSource(),"output",d.isSink()));}catch(Exception ignored){}
        return obj("cameras",cams,"usb",usb,"sensors",sensors,"audio",audio,"sources",new JSONArray(store.sources()),"sourceHealth",new JSONObject(sourceHealth),"sourceHints",store.receivedHints(),"relay",store.relay(),"broker",hardwareBroker==null?new JSONObject():hardwareBroker.snapshot());
    }
    private int battery(){Intent i=registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));if(i==null)return -1;int n=i.getIntExtra(BatteryManager.EXTRA_LEVEL,-1),s=i.getIntExtra(BatteryManager.EXTRA_SCALE,100);return s>0?n*100/s:-1;}
    private int temperature(){Intent i=registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));return i==null?-1:i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,-1);}
    private final class Bridge{
        final int token;Bridge(int t){token=t;}boolean valid(){return token==epoch&&active!=null;}
        @JavascriptInterface public String info(){if(!valid())return "{}";ReleaseStore.Bundle b=active;return obj("runtime","2.1.0","body",body.status(),"floatingVoice",FloatingFaceService.voiceSnapshot(),"floatingVision",FloatingVisionService.snapshot(),"abi",ReleaseStore.ABI,"version",b.version,"sequence",b.sequence,"battery",battery(),"temperatureTenthsC",temperature(),"memoryCount",personal.count(),"hardware",hardware(),"peers",network.snapshot(),"updateStatus",updateStatus).toString();}
        @JavascriptInterface public void revokeFloatingVoice(){ui.post(()->{if(valid()&&visible){pendingVoice=0;FloatingFaceService.disableAutoVoice(MainActivity.this);}});}
        @JavascriptInterface public void revokeFloatingVision(){ui.post(()->{if(valid()&&visible){pendingVision=0;FloatingVisionService.disable(MainActivity.this);}});}
        @JavascriptInterface public String identity(){return valid()?personal.identity():"null";}
        @JavascriptInterface public String birth(String n){try{return valid()?personal.birth(n):"null";}catch(Exception e){return "null";}}
        @JavascriptInterface public String remember(String j){try{return valid()?personal.remember(j):"{\"ok\":false}";}catch(Exception e){return obj("ok",false,"error",message(e)).toString();}}
        @JavascriptInterface public String searchMemory(String q){try{return valid()?personal.search(q):"[]";}catch(Exception e){return "[]";}}
        @JavascriptInterface public String searchFiles(String q){try{return valid()?personal.searchFiles(q):"[]";}catch(Exception e){return "[]";}}
        @JavascriptInterface public void healthy(){if(valid())store.healthy(active.sequence);}
        @JavascriptInterface public void requestUpdate(){if(valid()&&active.meta.optInt("abi")==1)MainActivity.this.requestUpdate(false);}
        @JavascriptInterface public String loadCognition(){return valid()?personal.loadCognition():"null";}
        @JavascriptInterface public String saveCognition(String raw){try{return valid()?personal.saveCognition(raw):"{\"ok\":false}";}catch(Exception e){return obj("ok",false,"error",message(e)).toString();}}
        @JavascriptInterface public void probe(String ordered,boolean peers){if(valid())MainActivity.this.probe(ordered,peers,token);}
        @JavascriptInterface public void activate(String id){if(valid())MainActivity.this.activate(id,token);}
        @JavascriptInterface public String capabilities(){if(!valid())return "{}";JSONObject caps=HardwareBroker.capabilities();try{caps.put("bodyApi",2);caps.put("body",body.status());}catch(Exception ignored){}return caps.toString();}
        @JavascriptInterface public String resource(String op,String raw){try{
            if(!valid()||op==null||raw==null||raw.length()>262144)return "{}";
            JSONObject arg=new JSONObject(raw);
            if("body.peripheral.authorize".equals(op)){if(!visible)return obj("ok",false,"error","Requiere pantalla visible").toString();ui.post(()->{if(valid()&&visible)body.authorizePeripheral(MainActivity.this,arg);});return obj("ok",true,"queued",true).toString();}
            return (op.startsWith("body.")?body.request(op,arg,visible):hardwareBroker.request(op,arg,visible)).toString();
        }catch(Exception e){return obj("ok",false,"error",message(e)).toString();}}
        @JavascriptInterface public boolean reportBrainFace(String state,String png){
            return valid()&&BrainFaceState.publish(MainActivity.this,state,png);
        }
        @JavascriptInterface public String publishLauncherIcon(String png){
            if(!valid()||!visible||shortcutPublisher==null)return obj("ok",false,"error","No disponible en esta sesión").toString();
            try{JSONObject id=new JSONObject(personal.identity());return shortcutPublisher.publish(id.getString("name"),png).toString();}catch(Exception e){return obj("ok",false,"error","Identidad no inicializada").toString();}
        }
        @JavascriptInterface public void pinLauncherIcon(){
            if(!valid()||!visible||shortcutPublisher==null)return;
            worker.execute(()->{if(valid()&&visible)event(obj("type","shortcut","message",shortcutPublisher.pin()));});
        }
        @JavascriptInterface public void hardwareSettings(){if(valid())ui.post(()->{if(visible)scheduleBodyPermissions();});}
        @JavascriptInterface public void sourceHints(){ui.post(()->{if(valid())hintDialog();});}
        @JavascriptInterface public void relaySettings(){ui.post(()->{if(valid())relayDialog();});}
        @JavascriptInterface public void announce(){if(valid())publishRelay(token);}
        @JavascriptInterface public void addSource(String s){ui.post(()->{if(valid())sourceDialog(s);});}
        @JavascriptInterface public void recovery(){ui.post(()->{if(valid())recoveryScreen("Configuración y recuperación");});}
        @JavascriptInterface public void community(){ui.post(()->{if(valid())communityDialog();});}
        @JavascriptInterface public void pickFile(String mime){ui.post(()->{if(valid())chooseFile(mime);});}
        @JavascriptInterface public void backup(){ui.post(()->{if(valid())passwordDialog(true);});}
        @JavascriptInterface public void restore(){ui.post(()->{if(valid())passwordDialog(false);});}
    }
    private void configureFloatingFace(boolean manual){
        if(isFinishing()||overlayPromptOpen)return;
        SharedPreferences p=FloatingFaceService.settings(this);
        if(manual&&FloatingFaceService.enabled(this)&&Settings.canDrawOverlays(this)){
            new AlertDialog.Builder(this).setTitle("Rostro flotante").setMessage("El rostro permanece visible fuera de la aplicación.").setPositiveButton("Mantener",(d,w)->startFloatingFace()).setNegativeButton("Desactivar",(d,w)->FloatingFaceService.disable(this)).show();return;
        }
        if(!manual&&p.getBoolean(FloatingFaceService.ASKED,false))return;
        overlayPromptOpen=true;
        new AlertDialog.Builder(this).setTitle("Rostro flotante")
          .setMessage("Permite que el robot esté contigo sobre otras aplicaciones. Tócalo para abrir la aplicación completa o arrástralo para cambiar su posición. La cámara autónoma y el micrófono requieren autorización independiente.")
          .setPositiveButton("Activar",(d,w)->{
            p.edit().putBoolean(FloatingFaceService.ASKED,true).putBoolean(FloatingFaceService.ENABLED,true).apply();
            if(Settings.canDrawOverlays(this)){startFloatingFace();return;}
            try{overlaySettingsPending=true;startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())));}
            catch(RuntimeException ex){overlaySettingsPending=false;FloatingFaceService.disable(this);toast("Autoriza Mostrar sobre otras aplicaciones desde Ajustes.");}
          }).setNegativeButton("Ahora no",(d,w)->{p.edit().putBoolean(FloatingFaceService.ASKED,true).apply();FloatingFaceService.disable(this);})
          .setOnDismissListener(d->{overlayPromptOpen=false;ui.postDelayed(this::maybeAutoSenses,300);}).show();
    }
    private void showChipMenu(View anchor){
        if(chipPopup!=null)chipPopup.dismiss();
        LinearLayout panel=ChipMenu.panel(this,action->{
            if(chipPopup!=null)chipPopup.dismiss();
            if("export".equals(action))passwordDialog(true);
            if("import".equals(action))passwordDialog(false);
        });
        ScrollView chipScroll=new ScrollView(this);chipScroll.addView(panel);chipPopup=new PopupWindow(chipScroll,Math.min(ChipMenu.dp(this,300),getResources().getDisplayMetrics().widthPixels-ChipMenu.dp(this,24)),-2,true);
        chipPopup.setBackgroundDrawable(ChipMenu.background(0xff08131e,0xff65e7ff,18,this));chipPopup.setElevation(ChipMenu.dp(this,12));chipPopup.setOutsideTouchable(true);
        chipPopup.showAtLocation(anchor,Gravity.BOTTOM|Gravity.RIGHT,ChipMenu.dp(this,14),ChipMenu.dp(this,70));
    }
    private void visionDialog(){
        new AlertDialog.Builder(this).setTitle("Visión autónoma")
          .setMessage("Estado: "+FloatingVisionService.detail()+"\n\nEl robot elige la cámara. No es necesario activar cada sesión.")
          .setItems(new String[]{"Autorizar visión autónoma","Desactivar visión autónoma"},(d,i)->{
            if(i==1){pendingVision=0;FloatingVisionService.disable(this);return;}
            authorizeVision();
          }).setNegativeButton("Cerrar",null).show();
    }
    private void authorizeVision(){
        if(!visible||isFinishing()||visionPromptOpen||visionPermissionPending)return;
        if(!FloatingFaceService.enabled(this)||!Settings.canDrawOverlays(this)){toast("Activa primero el rostro flotante y su permiso.");return;}
        visionPromptOpen=true;
        new AlertDialog.Builder(this).setTitle("Permitir visión autónoma del robot")
          .setMessage("Con tu autorización, el robot usará automáticamente la cámara frontal o trasera mientras esté flotando sobre otras aplicaciones y la pantalla esté desbloqueada. Analiza luz y movimiento localmente, no guarda fotografías ni videos ni envía imágenes. La cámara se pausa al bloquear la pantalla y al descansar. Puedes desactivar este permiso desde la notificación o los ajustes de Android en cualquier momento. Úsalo solo donde las personas presentes consientan la captura.")
          .setPositiveButton("Autorizar",(d,i)->{
            FloatingVisionService.preferences(this).edit().putBoolean(FloatingVisionService.ASKED,true).apply();
            pendingVision=1;
            ArrayList<String> permissions=new ArrayList<>();
            if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED)permissions.add(Manifest.permission.CAMERA);
            if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)permissions.add(Manifest.permission.POST_NOTIFICATIONS);
            if(permissions.isEmpty())startPendingVision();else{visionPermissionPending=true;requestPermissions(permissions.toArray(new String[0]),VISION);}
          })
          .setNegativeButton("Ahora no",(d,i)->{pendingVision=0;FloatingVisionService.disable(this);})
          .setOnCancelListener(d->{pendingVision=0;FloatingVisionService.disable(this);})
          .setOnDismissListener(d->{visionPromptOpen=false;ui.postDelayed(this::maybeAutoSenses,300);}).show();
    }
    private boolean visionPermissionsReady(){
        return checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED&&getSystemService(NotificationManager.class).areNotificationsEnabled();
    }
    private void startPendingVision(){
        if(pendingVision==0||visionPermissionPending||!visible||isFinishing())return;
        pendingVision=0;
        if(!visionPermissionsReady()){FloatingVisionService.disable(this);toast("Autoriza cámara y notificaciones para la visión autónoma.");return;}
        FloatingVisionService.preferences(this).edit().putBoolean(FloatingVisionService.ASKED,true).putBoolean(FloatingVisionService.ENABLED,true).apply();
        if(!FloatingVisionService.start(this))toast("Android no permitió iniciar la visión.");
        ui.postDelayed(this::maybeAutoSenses,300);
    }
    private void maybeAutoVision(){
        if(!visible||isFinishing()||overlayPromptOpen||visionPromptOpen||visionPermissionPending||pendingVision!=0||!FloatingFaceService.enabled(this)||!Settings.canDrawOverlays(this))return;
        SharedPreferences v=FloatingVisionService.preferences(this);
        if(!v.getBoolean(FloatingVisionService.ASKED,false)){authorizeVision();return;}
        if(v.getBoolean(FloatingVisionService.ENABLED,false)&&visionPermissionsReady())FloatingVisionService.start(this);
    }
    private void voiceDialog(){
        new AlertDialog.Builder(this).setTitle("Audición autónoma")
          .setMessage("Estado: "+FloatingFaceService.voiceDetail()+"\n\nEl robot detecta sonidos y, si hay reconocimiento local, puede escuchar su nombre y responder. No necesitas activar cada sesión.")
          .setItems(new String[]{"Autorizar audición autónoma","Desactivar audición autónoma"},(d,i)->{
            if(i==1){pendingVoice=0;FloatingFaceService.disableAutoVoice(this);return;}
            authorizeVoice();
          }).setNegativeButton("Cerrar",null).show();
    }
    private void authorizeVoice(){
        if(!visible||isFinishing()||visionPromptOpen||visionPermissionPending||voicePromptOpen||voicePermissionPending)return;
        if(!FloatingFaceService.enabled(this)||!Settings.canDrawOverlays(this)){toast("Activa primero el rostro flotante.");return;}
        voicePromptOpen=true;
        new AlertDialog.Builder(this).setTitle("Permitir audición autónoma")
          .setMessage("El robot podrá usar automáticamente el micrófono mientras flota sobre otras aplicaciones y la pantalla esté desbloqueada. Detecta sonidos localmente; cuando hay actividad, intenta reconocer voz con el motor local de Android, si está instalado. No guarda grabaciones ni transcripciones ni usa reconocimiento por Internet. Se pausa al bloquear, durante llamadas, al descansar o al abrir el robot. Puedes desactivar la escucha desde la notificación o los ajustes de Android. Úsalo donde las personas presentes consientan la captura.")
          .setPositiveButton("Autorizar",(d,i)->{
            FloatingFaceService.voicePreferences(this).edit().putBoolean(FloatingFaceService.ASKED,true).apply();
            pendingVoice=1;
            ArrayList<String> permissions=new ArrayList<>();
            if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)permissions.add(Manifest.permission.RECORD_AUDIO);
            if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)permissions.add(Manifest.permission.POST_NOTIFICATIONS);
            if(permissions.isEmpty())startPendingVoice();else{voicePermissionPending=true;requestPermissions(permissions.toArray(new String[0]),VOICE);}
          })
          .setNegativeButton("Ahora no",(d,i)->{pendingVoice=0;FloatingFaceService.disableAutoVoice(this);})
          .setOnCancelListener(d->{pendingVoice=0;FloatingFaceService.disableAutoVoice(this);})
          .setOnDismissListener(d->voicePromptOpen=false).show();
    }
    private boolean voicePermissionsReady(){return checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED&&getSystemService(NotificationManager.class).areNotificationsEnabled();}
    private void startPendingVoice(){
        if(pendingVoice==0||voicePermissionPending||!visible||isFinishing())return;
        pendingVoice=0;
        if(!voicePermissionsReady()){FloatingFaceService.disableAutoVoice(this);toast("Autoriza micrófono y notificaciones.");return;}
        FloatingFaceService.voicePreferences(this).edit().putBoolean(FloatingFaceService.ASKED,true).putBoolean(FloatingFaceService.ENABLED,true).apply();
        if(!FloatingFaceService.startVoice(this))toast("Android no permitió iniciar la audición.");
    }
    private void maybeAutoSenses(){
        if(!visible||isFinishing()||overlayPromptOpen||visionPromptOpen||visionPermissionPending||voicePromptOpen||voicePermissionPending||pendingVision!=0||pendingVoice!=0||!FloatingFaceService.enabled(this)||!Settings.canDrawOverlays(this))return;
        maybeAutoVision();
        if(visionPromptOpen||visionPermissionPending||pendingVision!=0)return;
        SharedPreferences v=FloatingFaceService.voicePreferences(this);
        if(!v.getBoolean(FloatingFaceService.ASKED,false)){authorizeVoice();return;}
        if(v.getBoolean(FloatingFaceService.ENABLED,false)&&voicePermissionsReady())FloatingFaceService.startVoice(this);
    }
    private void startFloatingFace(){
        if(!FloatingFaceService.startIfAllowed(this)){toast("Android no pudo iniciar el rostro flotante. Revisa el permiso.");return;}
        ui.postDelayed(this::maybeAutoSenses,450);
        // The service remains controllable from this menu even when notification permission is denied.
    }
    @Override protected void onStart(){super.onStart();FloatingFaceService.hostVisible(true);FloatingVisionService.hostVisible(true);}
    @Override protected void onStop(){super.onStop();FloatingFaceService.hostVisible(false);FloatingVisionService.hostVisible(false);}
    private void maybeAutoBodyPermissions(){
        if(body==null||!visible||!hasWindowFocus()||isFinishing()||isDestroyed()||bodyPermissionPending||overlayPromptOpen||overlaySettingsPending||visionPromptOpen||visionPermissionPending||voicePromptOpen||voicePermissionPending||pendingVision!=0||pendingVoice!=0||mediaRequest!=null)return;
        if(!FloatingFaceService.settings(this).getBoolean(FloatingFaceService.ASKED,false))return;
        if(FloatingFaceService.enabled(this)&&Settings.canDrawOverlays(this)&&(!FloatingVisionService.preferences(this).getBoolean(FloatingVisionService.ASKED,false)||!FloatingFaceService.voicePreferences(this).getBoolean(FloatingFaceService.ASKED,false)))return;
        String[] requested=body.initialPermissions(this);
        if(requested.length==0)return;
        bodyPermissionPending=true;
        try{requestPermissions(requested,73);body.markPermissionsAsked(requested);}
        catch(RuntimeException ex){bodyPermissionPending=false;body.markPermissionsAsked(requested);}
    }
    private void scheduleBodyPermissions(){ui.removeCallbacks(bodyPermissionTask);ui.postDelayed(bodyPermissionTask,1600);}
    @Override public void onWindowFocusChanged(boolean hasFocus){super.onWindowFocusChanged(hasFocus);if(hasFocus)scheduleBodyPermissions();else ui.removeCallbacks(bodyPermissionTask);}
    @Override protected void onPostResume(){
        super.onPostResume();scheduleBodyPermissions();ui.removeCallbacks(discoveryTask);ui.postDelayed(discoveryTask,3000);
        startPendingVoice();startPendingVision();
        if(overlaySettingsPending){overlaySettingsPending=false;if(!Settings.canDrawOverlays(this)){FloatingFaceService.disable(this);toast("Rostro flotante sin autorización. Puedes autorizarlo desde los ajustes de Android.");}}
        if(FloatingFaceService.enabled(this)&&Settings.canDrawOverlays(this))startFloatingFace();
        else if(!FloatingFaceService.settings(this).getBoolean(FloatingFaceService.ASKED,false))ui.postDelayed(()->{if(visible&&!isFinishing())configureFloatingFace(false);},800);
    }
    @Override protected void onResume(){super.onResume();visible=true;if(active==null&&store!=null&&personal!=null){ui.removeCallbacks(recoveryRetry);ui.postDelayed(recoveryRetry,1500);}if(body!=null){body.foreground(true);body.refresh(false);}if(hardwareBroker!=null)hardwareBroker.resume();if(web!=null){web.onResume();web.evaluateJavascript("if(window.robotResume)window.robotResume();if(window.robotFaceStateSync)window.robotFaceStateSync();if(window.robotVisionStateSync)window.robotVisionStateSync()",null);}}
    @Override protected void onPause(){ui.removeCallbacks(discoveryTask);visible=false;if(body!=null)body.foreground(false);if(hardwareBroker!=null)hardwareBroker.pause();if(web!=null){web.evaluateJavascript("if(typeof stopVision==='function')stopVision();if(typeof stopMic==='function')stopMic();if(window.robotFaceStateSync)window.robotFaceStateSync();if(window.robotVisionStateSync)window.robotVisionStateSync();",null);web.onPause();}super.onPause();}
    @Override public void onBackPressed(){if(web!=null){web.evaluateJavascript("document.getElementById(\'panel\')&&(document.getElementById(\'panel\').hidden=true)",null);moveTaskToBack(true);}else if(active!=null)openBrain(active);else moveTaskToBack(true);}
    @Override protected void onDestroy(){ui.removeCallbacks(discoveryTask);ui.removeCallbacks(recoveryRetry);ui.removeCallbacks(bodyPermissionTask);if(chipPopup!=null)chipPopup.dismiss();epoch++;disposeWeb();if(network!=null)network.close();if(hardwareBroker!=null)hardwareBroker.close();worker.shutdownNow();if(pendingPassword!=null)Arrays.fill(pendingPassword,'\0');super.onDestroy();}
}
