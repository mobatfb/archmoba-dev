package com.archmoba.robotruntime;
import android.content.Context;
import android.util.AtomicFile;
import java.io.File;
import java.io.IOException;

/** Only the public configuration is fetched; no backup data or passwords are transmitted. */
final class BackupPolicyStore {
    static final String URL="https://raw.githubusercontent.com/mobatfb/archmoba-dev/main/ROBOT/channel/backup-password.properties";
    private final File cache;
    private final ReleaseStore transport;
    BackupPolicyStore(Context context,ReleaseStore transport){
        this.cache=new File(context.getFilesDir(),"backup-password-policy.properties");
        this.transport=transport;
    }
    synchronized BackupPassword refresh()throws IOException{
        BackupPassword previous=null;
        try{previous=BackupPassword.parse(ReleaseStore.read(new AtomicFile(cache).openRead(),BackupPassword.MAX_BYTES));}
        catch(Exception ignored){}
        try{
            byte[] bytes=transport.download(URL,BackupPassword.MAX_BYTES);
            BackupPassword next=BackupPassword.select(previous,BackupPassword.parse(bytes));
            if(previous==null||!next.same(previous))ReleaseStore.write(cache,bytes);
            return next;
        }catch(Exception ex){
            if(previous!=null)return previous;
            throw new IOException("No hay configuración de respaldo disponible. Conéctate a Internet una vez para obtenerla.",ex);
        }
    }
}
