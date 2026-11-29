package com.archmoba.colibri;

import android.app.backup.BackupManager;
import android.content.Context;
import android.database.Cursor;
import android.provider.DocumentsContract;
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
    private static final int MAX_BYTES = 8 * 1024 * 1024;
    private static final String TREE = "folder_tree", DIRECTORY = "folder_document", STATUS = "folder_status";
    private static final String PRIMARY = "config.json", PREVIOUS = "config.previous.json";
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
            if (uri != null) {
                try { save(c, Uri.parse(uri)); }
                catch (Exception error) { Log.w("ColibriBackup", "No se actualizó el respaldo vinculado", error); }
            }
            if (folderLinked(c)) {
                try { saveFolder(c, activeTree(c), activeDirectory(c)); status(c, "Último guardado: " + new java.util.Date()); }
                catch (Exception error) { status(c, "No se pudo guardar. Revisa la carpeta."); Log.w("ColibriBackup", "Carpeta no disponible", error); }
            }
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
                if (importing) changed(c);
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

    private static byte[] snapshot(Context c) throws Exception {
        SharedPreferences p = c.getSharedPreferences(DockPosition.PREFS, Context.MODE_PRIVATE);
        JSONObject json = new JSONObject();
        json.put("format", "COLIBRI-config");
        java.util.List<String> entries = AppStore.selected(c);
        boolean hasLinks = false;
        for (String id : entries) if (CustomLink.isLink(id)) { hasLinks = true; break; }
        JSONObject images = IconStore.snapshot(c, entries);
        json.put("version", images.length() > 0 ? 3 : hasLinks ? 2 : 1);
        json.put("apps", new JSONArray(entries));
        if (images.length() > 0) json.put("icons", images);
        json.put("saved_at", System.currentTimeMillis());
        json.put("x", p.getFloat(DockPosition.X, 1f));
        if (p.contains(DockPosition.Y)) json.put("y", p.getFloat(DockPosition.Y, 0.5f));
        else json.put("legacy_y_dp", p.getInt(DockPosition.LEGACY_Y, 0));
        byte[] bytes = json.toString(2).getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_BYTES) throw new IllegalArgumentException("Respaldo demasiado grande");
        return bytes;
    }

    private static void save(Context c, Uri uri) throws Exception {
        writeBytes(c, uri, snapshot(c));
    }

    private static void writeBytes(Context c, Uri uri, byte[] bytes) throws Exception {
        try (OutputStream out = c.getContentResolver().openOutputStream(uri, "wt")) {
            if (out == null) throw new IllegalStateException("Archivo no disponible");
            out.write(bytes);
        }
    }

    private static byte[] readBytes(Context c, Uri uri) throws Exception {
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
        return bytes.toByteArray();
    }

    private static void restore(Context c, Uri uri) throws Exception {
        applySnapshot(c, parse(c, readBytes(c, uri)));
    }

    private static final class Snapshot {
        final JSONArray list;
        final JSONObject icons;
        final float x, y;
        final boolean hasY;
        final int legacy;
        final long time;
        Snapshot(JSONArray list, JSONObject icons, double x, double y, boolean hasY, int legacy, long time) {
            this.list=list; this.icons=icons; this.x=(float)x; this.y=(float)y;
            this.hasY=hasY; this.legacy=legacy; this.time=time;
        }
    }

    private static Snapshot parse(Context c, byte[] bytes) throws Exception {
        JSONObject json = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
        int version = json.getInt("version");
        if (!"COLIBRI-config".equals(json.getString("format")) || (version < 1 || version > 3))
            throw new IllegalArgumentException("Formato incompatible");
        JSONArray source = json.getJSONArray("apps");
        if (source.length() > 3000) throw new IllegalArgumentException("Demasiados accesos");
        LinkedHashSet<String> apps = new LinkedHashSet<>();
        int links = 0;
        for (int i = 0; i < source.length(); i++) {
            String pkg = source.getString(i);
            if (CustomLink.isLink(pkg)) {
                CustomLink link = CustomLink.read(pkg);
                if (version < 2 || link == null || ++links > 100)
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
        JSONObject images = version >= 3 ? json.getJSONObject("icons") : new JSONObject();
        IconStore.validate(images, apps);
        JSONArray list = new JSONArray();
        for (String pkg : apps) list.put(pkg);
        return new Snapshot(list, images, x, y, json.has("y"), legacy, json.optLong("saved_at", 0L));
    }

    private static void applySnapshot(Context c, Snapshot snapshot) throws Exception {
        // La configuración completa fue validada antes de sustituir datos locales.
        IconStore.restore(c, snapshot.icons);
        c.getSharedPreferences(AppStore.PREFS, Context.MODE_PRIVATE)
                .edit().putString(AppStore.KEY, snapshot.list.toString()).apply();
        SharedPreferences.Editor p = c.getSharedPreferences(DockPosition.PREFS, Context.MODE_PRIVATE)
                .edit().putFloat(DockPosition.X, snapshot.x);
        if (snapshot.hasY) p.putFloat(DockPosition.Y, snapshot.y);
        else p.remove(DockPosition.Y).putInt(DockPosition.LEGACY_Y, snapshot.legacy);
        p.apply();
    }

    private static SharedPreferences links(Context c) {
        return c.getSharedPreferences(LINK_PREFS, Context.MODE_PRIVATE);
    }
    private static Uri activeTree(Context c) {
        return Uri.parse(links(c).getString(TREE, ""));
    }
    private static Uri activeDirectory(Context c) {
        return Uri.parse(links(c).getString(DIRECTORY, ""));
    }
    static boolean folderLinked(Context c) {
        String tree = links(c).getString(TREE, null), dir = links(c).getString(DIRECTORY, null);
        if (tree == null || dir == null) return false;
        try {
            for (UriPermission permission : c.getContentResolver().getPersistedUriPermissions())
                if (permission.getUri().toString().equals(tree)
                        && permission.isReadPermission() && permission.isWritePermission()) return true;
        } catch (RuntimeException ignored) {}
        return false;
    }
    static String folderMessage(Context c) {
        return links(c).getString(STATUS, "Sin guardado confirmado.");
    }
    private static void status(Context c, String message) {
        links(c).edit().putString(STATUS, message).apply();
    }

    static void attachFolder(Context context, Uri tree, int flags, Result callback) {
        Context c = context.getApplicationContext();
        IO.execute(() -> {
            boolean ok = false;
            String message;
            try {
                if (!"content".equals(tree.getScheme()) || !DocumentsContract.isTreeUri(tree))
                    throw new IllegalArgumentException("Carpeta inválida");
                int grants = flags & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                if (grants != (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION))
                    throw new SecurityException("Permiso de lectura y escritura necesario");
                c.getContentResolver().takePersistableUriPermission(tree, grants);
                Uri selected = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
                Uri directory = "COLIBRI".equalsIgnoreCase(displayName(c, selected)) ? selected
                        : find(c, tree, selected, "COLIBRI", DocumentsContract.Document.MIME_TYPE_DIR);
                if (directory == null) {
                    directory = DocumentsContract.createDocument(c.getContentResolver(), selected,
                            DocumentsContract.Document.MIME_TYPE_DIR, "COLIBRI");
                    if (directory == null) throw new IllegalStateException("No se pudo crear COLIBRI");
                }
                Uri main = find(c, tree, directory, PRIMARY, null);
                Uri previous = find(c, tree, directory, PREVIOUS, null);
                Snapshot first = tryRead(c, main), second = tryRead(c, previous);
                Snapshot existing = newest(first, second);
                boolean restored = existing != null;
                if (restored) applySnapshot(c, existing);
                else if (main != null || previous != null) {
                    // Nunca pisar automáticamente una copia que no sabemos interpretar.
                    throw new IllegalArgumentException("Hay copias existentes pero no son válidas");
                } else saveFolder(c, tree, directory);
                links(c).edit().putString(TREE, tree.toString())
                        .putString(DIRECTORY, directory.toString()).apply();
                try { new BackupManager(c).dataChanged(); } catch (RuntimeException ignored) {}
                ok = true;
                message = restored ? "Configuración e iconos recuperados. Guardado automático activo."
                        : "Carpeta COLIBRI creada. Guardado automático activo.";
                status(c, message);
            } catch (Exception error) {
                message = "No se pudo vincular la carpeta. Comprueba permisos y copias existentes.";
                Log.w("ColibriBackup", "No se pudo vincular carpeta", error);
            }
            final boolean success = ok;
            final String result = message;
            MAIN.post(() -> callback.done(success, result));
        });
    }

    static void flushFolder(Context context, Result callback) {
        Context c = context.getApplicationContext();
        IO.execute(() -> {
            boolean ok = false;
            String message;
            try {
                if (!folderLinked(c)) throw new SecurityException("Carpeta sin permiso");
                saveFolder(c, activeTree(c), activeDirectory(c));
                message = "Configuración e iconos guardados en COLIBRI.";
                status(c, "Último guardado: " + new java.util.Date());
                ok = true;
            } catch (Exception error) {
                message = "No se pudo guardar. Vuelve a vincular la carpeta.";
                status(c, message);
            }
            final boolean success = ok;
            final String result = message;
            MAIN.post(() -> callback.done(success, result));
        });
    }

    private static String displayName(Context c, Uri document) throws Exception {
        try (Cursor cursor = c.getContentResolver().query(document,
                new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
            if (cursor == null || !cursor.moveToFirst()) throw new IllegalStateException("Carpeta no disponible");
            return cursor.getString(0);
        }
    }

    private static Uri find(Context c, Uri tree, Uri directory, String name, String mime) throws Exception {
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree,
                DocumentsContract.getDocumentId(directory));
        try (Cursor cursor = c.getContentResolver().query(children,
                new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE},
                null, null, null)) {
            if (cursor == null) throw new IllegalStateException("Carpeta no disponible");
            while (cursor.moveToNext()) {
                if (!name.equalsIgnoreCase(cursor.getString(1))) continue;
                String type = cursor.getString(2);
                if (mime != null && !mime.equals(type)) throw new IllegalArgumentException("Nombre ocupado");
                if (mime == null && DocumentsContract.Document.MIME_TYPE_DIR.equals(type))
                    throw new IllegalArgumentException("Nombre ocupado");
                return DocumentsContract.buildDocumentUriUsingTree(tree, cursor.getString(0));
            }
        }
        return null;
    }

    private static Snapshot tryRead(Context c, Uri file) {
        if (file == null) return null;
        try { return parse(c, readBytes(c, file)); }
        catch (Exception error) { return null; }
    }

    private static Snapshot newest(Snapshot a, Snapshot b) {
        if (a == null) return b;
        if (b == null) return a;
        return a.time >= b.time ? a : b;
    }

    private static void saveFolder(Context c, Uri tree, Uri directory) throws Exception {
        Uri main = find(c, tree, directory, PRIMARY, null);
        Uri prev = find(c, tree, directory, PREVIOUS, null);
        Snapshot a = tryRead(c, main), b = tryRead(c, prev);
        if ((main != null || prev != null) && a == null && b == null)
            throw new IllegalStateException("No hay copia verificable; conservar archivos");
        // Alternar los archivos: siempre conservar la última copia validada mientras se escribe la otra.
        boolean writeMain = a == null || (b != null && a.time < b.time);
        Uri target = writeMain ? main : prev;
        if (target == null) {
            target = DocumentsContract.createDocument(c.getContentResolver(), directory,
                    "application/json", writeMain ? PRIMARY : PREVIOUS);
            if (target == null) throw new IllegalStateException("No se pudo crear copia");
        }
        byte[] bytes = snapshot(c);
        writeBytes(c, target, bytes);
        if (tryRead(c, target) == null) throw new IllegalStateException("Verificación de copia fallida");
    }

    private ColibriBackup() {}
}
