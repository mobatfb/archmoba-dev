package com.archmoba.colibri;

import android.app.backup.BackupManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.UriPermission;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Respaldo portable autorizado por el usuario mediante Storage Access Framework. */
final class ColibriBackup {
    private static final String LINK_PREFS = "colibri_backup_link";
    private static final String LINK = "document_uri";
    private static final int MAX_BYTES = 1024 * 1024;
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    interface Result {
        void done(boolean success, String message);
    }

    static void changed(Context context) {
        Context c = context.getApplicationContext();
        try { new BackupManager(c).dataChanged(); }
        catch (RuntimeException ignored) {}
        IO.execute(() -> {
            String uri = c.getSharedPreferences(LINK_PREFS, Context.MODE_PRIVATE)
                    .getString(LINK, null);
            if (uri == null) return;
            try { save(c, Uri.parse(uri)); }
            catch (Exception error) { Log.w("ColibriBackup", "No se actualizó el respaldo vinculado", error); }
        });
    }

    static void transfer(Context context, Uri uri, int flags, boolean importing, Result callback) {
        Context c = context.getApplicationContext();
        IO.execute(() -> {
            boolean success = false;
            String message;
            try {
                if (!"content".equals(uri.getScheme())) throw new IllegalArgumentException("URI inválida");
                if (importing) restore(c, uri);
                else save(c, uri);
                boolean linked = link(c, uri, flags);
                if (importing) {
                    try { new BackupManager(c).dataChanged(); }
                    catch (RuntimeException ignored) {}
                }
                success = true;
                message = (importing ? "Configuración recuperada." : "Respaldo guardado.")
                        + (linked ? " Se actualizará automáticamente." : " Copia manual; sin permiso de actualización automática.");
            } catch (Exception error) {
                Log.w("ColibriBackup", "Error de respaldo", error);
                message = importing ? "Archivo no válido o inaccesible; no se pudo restaurar."
                        : "No se pudo guardar el respaldo.";
            }
            final boolean ok = success;
            final String result = message;
            MAIN.post(() -> callback.done(ok, result));
        });
    }

    private static boolean link(Context c, Uri uri, int flags) {
        try {
            int grants = flags & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            if ((grants & Intent.FLAG_GRANT_WRITE_URI_PERMISSION) == 0) return false;
            c.getContentResolver().takePersistableUriPermission(uri, grants);
            boolean writable = false;
            for (UriPermission permission : c.getContentResolver().getPersistedUriPermissions()) {
                if (uri.equals(permission.getUri()) && permission.isWritePermission()) writable = true;
            }
            if (!writable) return false;
            c.getSharedPreferences(LINK_PREFS, Context.MODE_PRIVATE)
                    .edit().putString(LINK, uri.toString()).apply();
            return true;
        } catch (RuntimeException error) {
            return false;
        }
    }

    private static void save(Context c, Uri uri) throws Exception {
        SharedPreferences p = c.getSharedPreferences(DockPosition.PREFS, Context.MODE_PRIVATE);
        JSONObject json = new JSONObject();
        json.put("format", "COLIBRI-config");
        java.util.List<String> entries = AppStore.selected(c);
        boolean hasLinks = false;
        for (String id : entries) if (CustomLink.isLink(id)) { hasLinks = true; break; }
        json.put("version", hasLinks ? 2 : 1);
        json.put("apps", new JSONArray(entries));
        json.put("x", p.getFloat(DockPosition.X, 1f));
        if (p.contains(DockPosition.Y)) json.put("y", p.getFloat(DockPosition.Y, 0.5f));
        else json.put("legacy_y_dp", p.getInt(DockPosition.LEGACY_Y, 0));
        byte[] bytes = json.toString(2).getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_BYTES) throw new IllegalArgumentException("Respaldo demasiado grande");
        try (OutputStream out = c.getContentResolver().openOutputStream(uri, "wt")) {
            if (out == null) throw new IllegalStateException("Archivo no disponible");
            out.write(bytes);
        }
    }

    private static void restore(Context c, Uri uri) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IllegalStateException("Archivo no disponible");
            byte[] buffer = new byte[4096];
            int read;
            while ((read = in.read(buffer)) != -1) {
                if (bytes.size() + read > MAX_BYTES) throw new IllegalArgumentException("Archivo demasiado grande");
                bytes.write(buffer, 0, read);
            }
        }
        JSONObject json = new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
        int version = json.getInt("version");
        if (!"COLIBRI-config".equals(json.getString("format")) || (version != 1 && version != 2))
            throw new IllegalArgumentException("Formato incompatible");
        JSONArray source = json.getJSONArray("apps");
        if (source.length() > 3000) throw new IllegalArgumentException("Demasiados accesos");
        LinkedHashSet<String> apps = new LinkedHashSet<>();
        int links = 0;
        for (int i = 0; i < source.length(); i++) {
            String pkg = source.getString(i);
            if (CustomLink.isLink(pkg)) {
                CustomLink link = CustomLink.read(pkg);
                if (version != 2 || link == null || ++links > 100)
                    throw new IllegalArgumentException("Enlace inválido");
                apps.add(CustomLink.encode(link.label, link.url, link.icon));
                continue;
            }
            if (pkg.length() > 255 || !pkg.matches("[A-Za-z0-9_]+([.][A-Za-z0-9_]+)+"))
                throw new IllegalArgumentException("Identificador inválido");
            if (!c.getPackageName().equals(pkg)) apps.add(pkg);
        }
        double x = json.getDouble("x");
        double y = json.has("y") ? json.getDouble("y") : 0.5;
        int legacy = json.optInt("legacy_y_dp", 0);
        if (!Double.isFinite(x) || x < 0 || x > 1 || !Double.isFinite(y) || y < 0 || y > 1
                || Math.abs((long) legacy) > 10000)
            throw new IllegalArgumentException("Posición inválida");
        // Validar todo antes de escribir; las apps ausentes no se eliminan del respaldo.
        JSONArray list = new JSONArray();
        for (String pkg : apps) list.put(pkg);
        c.getSharedPreferences(AppStore.PREFS, Context.MODE_PRIVATE)
                .edit().putString(AppStore.KEY, list.toString()).apply();
        SharedPreferences.Editor p = c.getSharedPreferences(DockPosition.PREFS, Context.MODE_PRIVATE)
                .edit().putFloat(DockPosition.X, (float) x);
        if (json.has("y")) p.putFloat(DockPosition.Y, (float) y);
        else p.remove(DockPosition.Y).putInt(DockPosition.LEGACY_Y, legacy);
        p.apply();
    }

    private ColibriBackup() {}
}
