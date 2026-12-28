package com.archmoba.colibri;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.app.NotificationManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Historial local y acotado; no incluye contenido de avisos, apps seleccionadas ni identificadores. */
final class RuntimeDiagnostics {
    private static final String PREFS = "colibri_diagnostic";
    private static final String KEY = "events";
    private static final int MAX_CHARS = 5000;

    static String limit(String value) {
        if (value == null) return "";
        String safe = value.replace('\n', ' ').replace('\r', ' ');
        return safe.length() > 220 ? safe.substring(0, 220) + "…" : safe;
    }

    private static String date(long ms) {
        return new SimpleDateFormat("MM-dd HH:mm:ss", Locale.ROOT).format(new Date(ms));
    }

    static synchronized void event(Context c, String message) {
        try {
            SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String old = p.getString(KEY, "");
            String value = old + date(System.currentTimeMillis()) + " " + limit(message) + "\n";
            if (value.length() > MAX_CHARS) {
                int split = value.indexOf('\n', value.length()-MAX_CHARS);
                if (split >= 0) value = value.substring(split+1);
            }
            // Persistir de forma asíncrona para no bloquear los toques.
            p.edit().putString(KEY, value).apply();
        } catch (RuntimeException ignored) {}
    }

    static String report(Context c) {
        StringBuilder out = new StringBuilder("COLIBRÍ v0.35.1 · ");
        out.append(c.getPackageName()).append("\n");
        out.append(Build.MANUFACTURER).append(" ").append(Build.MODEL)
                .append(" · Android ").append(Build.VERSION.RELEASE).append("\n");
        out.append("Estado: ").append(DockService.status()).append("\n");
        out.append("Superposición: ").append(Settings.canDrawOverlays(c)).append("\n");
        out.append("Activado: ").append(RecoveryReceiver.enabled(c)).append("\n");
        out.append("Carpeta autorizada: ").append(ColibriBackup.folderLinked(c)).append("\n");
        out.append("Prueba CPU: ").append(DockService.wakeTestStatus()).append("\n");
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        out.append("Exclusión batería Android: ").append(pm != null && pm.isIgnoringBatteryOptimizations(c.getPackageName())).append("\n");
        out.append("Notificaciones permitidas: ").append(nm != null && nm.areNotificationsEnabled()).append("\n");
        out.append("\nCIERRES REGISTRADOS POR ANDROID\n");
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
                List<ApplicationExitInfo> exits = am == null ? java.util.Collections.emptyList()
                        : am.getHistoricalProcessExitReasons(null, 0, 5);
                if (exits.isEmpty()) out.append("Sin registros disponibles.\n");
                for (ApplicationExitInfo exit : exits) {
                    out.append(date(exit.getTimestamp())).append(" | ")
                            .append(reason(exit.getReason())).append(" (").append(exit.getReason())
                            .append(") | estado ").append(exit.getStatus())
                            .append(" | ").append(limit(exit.getDescription())).append("\n");
                }
            } catch (RuntimeException error) { out.append("Historial no disponible.\n"); }
        } else out.append("Disponible desde Android 11.\n");
        out.append("\nEVENTOS DEL FLOTANTE\n")
                .append(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, ""));
        return out.toString();
    }

    private static String reason(int reason) {
        switch (reason) {
            case 1: return "Salida propia";
            case 2: return "Señal del sistema";
            case 3: return "Memoria insuficiente";
            case 4: return "Fallo Java";
            case 5: return "Fallo nativo";
            case 6: return "ANR (no responde)";
            case 7: return "Fallo de inicialización";
            case 8: return "Cambio de permisos";
            case 9: return "Recursos excesivos";
            case 10: return "USER_REQUESTED (solicitud o actualización)";
            case 11: return "Usuario detenido";
            case 12: return "Dependencia perdida";
            case 13: return "Otro cierre del sistema";
            case 14: return "Congelación";
            case 15: return "Cambio de estado de paquete";
            case 16: return "Actualización de paquete";
            default: return "Causa desconocida";
        }
    }
    private RuntimeDiagnostics() {}
}
