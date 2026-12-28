package com.archmoba.colibri;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.Iterator;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

/** Copias PNG de tamaño acotado, independientes de la galería original. */
final class IconStore {
    static final String PREFS = "colibri_custom_icons";
    private static final int SIZE = 96;
    private static final int MAX_BYTES = 48 * 1024;
    private static final int MAX_ICONS = 100;
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean has(Context c, String id) { return prefs(c).contains(id); }

    static Drawable drawable(Context c, String id) {
        try {
            String data = prefs(c).getString(id, null);
            if (data == null) return null;
            byte[] bytes = pngBytes(data);
            Bitmap b = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
            return b == null ? null : new BitmapDrawable(c.getResources(), b);
        } catch (Exception ignored) { return null; }
    }

    static void move(Context c, String previous, String next) {
        if (previous == null || previous.equals(next)) return;
        SharedPreferences p = prefs(c);
        String old = p.getString(previous, null);
        if (old != null) p.edit().remove(previous).putString(next, old).apply();
    }

    static void remove(Context c, String id) {
        prefs(c).edit().remove(id).apply();
    }

    static void reset(Context c, String id) {
        remove(c, id);
        ColibriBackup.changed(c);
    }

    interface Result { void done(boolean success, String message); }

    static void importImage(Context context, String id, Uri uri, Result callback) {
        Context c = context.getApplicationContext();
        IO.execute(() -> {
            String encoded = null;
            try {
                if (!"content".equals(uri.getScheme())) throw new IllegalArgumentException();
                BitmapFactory.Options bounds = new BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                try (InputStream in = c.getContentResolver().openInputStream(uri)) {
                    if (in == null) throw new IllegalArgumentException();
                    BitmapFactory.decodeStream(in, null, bounds);
                }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0
                        || bounds.outWidth > 32768 || bounds.outHeight > 32768)
                    throw new IllegalArgumentException();
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inSampleSize = 1;
                while (Math.max(bounds.outWidth, bounds.outHeight) / opts.inSampleSize > 256)
                    opts.inSampleSize *= 2;
                Bitmap original;
                try (InputStream in = c.getContentResolver().openInputStream(uri)) {
                    if (in == null) throw new IllegalArgumentException();
                    original = BitmapFactory.decodeStream(in, null, opts);
                }
                if (original == null) throw new IllegalArgumentException();
                Bitmap result = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
                float scale = (float) SIZE / Math.max(original.getWidth(), original.getHeight());
                float w = original.getWidth()*scale, h = original.getHeight()*scale;
                new Canvas(result).drawBitmap(original, null,
                        new RectF((SIZE-w)/2, (SIZE-h)/2, (SIZE+w)/2, (SIZE+h)/2),
                        new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG));
                original.recycle();
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                result.compress(Bitmap.CompressFormat.PNG, 100, out);
                result.recycle();
                if (out.size() > MAX_BYTES) throw new IllegalArgumentException();
                encoded = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
            } catch (Exception | OutOfMemoryError ignored) {}
            final String png = encoded;
            MAIN.post(() -> {
                if (png == null) { callback.done(false, "No se pudo leer esa imagen."); return; }
                if (!AppStore.selected(c).contains(id)) { callback.done(false, "El acceso ya no existe."); return; }
                SharedPreferences p = prefs(c);
                if (!p.contains(id) && p.getAll().size() >= MAX_ICONS) {
                    callback.done(false, "Límite de 100 imágenes personalizadas."); return;
                }
                p.edit().putString(id, png).apply();
                ColibriBackup.changed(c);
                callback.done(true, "Icono personalizado guardado.");
            });
        });
    }

    private static byte[] pngBytes(String value) {
        if (value == null || value.length() > MAX_BYTES*2) throw new IllegalArgumentException();
        byte[] bytes = Base64.decode(value, Base64.DEFAULT);
        if (bytes.length < 8 || bytes.length > MAX_BYTES) throw new IllegalArgumentException();
        return bytes;
    }

    static JSONObject snapshot(Context c, java.util.List<String> ids) throws Exception {
        JSONObject out = new JSONObject();
        SharedPreferences p = prefs(c);
        for (String id : ids) {
            String image = p.getString(id, null);
            if (image != null) out.put(id, image);
        }
        return out;
    }

    static void validate(JSONObject images, Set<String> ids) throws Exception {
        if (images.length() > MAX_ICONS) throw new IllegalArgumentException("Demasiados iconos");
        Iterator<String> it = images.keys();
        while (it.hasNext()) {
            String id = it.next();
            if (!ids.contains(id)) throw new IllegalArgumentException("Icono sin acceso");
            byte[] bytes = pngBytes(images.getString(id));
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
            if (!"image/png".equals(o.outMimeType) || o.outWidth <= 0 || o.outHeight <= 0
                    || o.outWidth > SIZE || o.outHeight > SIZE)
                throw new IllegalArgumentException("Imagen inválida");
            Bitmap verified = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
            if (verified == null) throw new IllegalArgumentException("PNG inválido");
            verified.recycle();
        }
    }

    static void restore(Context c, JSONObject images) throws Exception {
        SharedPreferences.Editor edit = prefs(c).edit().clear();
        Iterator<String> it = images.keys();
        while (it.hasNext()) {
            String id = it.next();
            edit.putString(id, images.getString(id));
        }
        edit.apply();
    }
    private IconStore() {}
}
