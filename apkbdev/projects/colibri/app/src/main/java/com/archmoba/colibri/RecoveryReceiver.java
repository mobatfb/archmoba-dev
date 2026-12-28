package com.archmoba.colibri;

import android.app.ActivityManager;
import android.app.AlarmManager;
import android.app.ApplicationExitInfo;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import java.util.List;

/**
 * Respaldo inexacto y no despertador para pérdidas del proceso.
 * Solo funciona mientras el usuario mantiene COLIBRÍ activado.
 */
public final class RecoveryReceiver extends BroadcastReceiver {
    private static final String PREFS = "colibri_runtime";
    private static final String ACTIVE = "enabled";
    private static final String USER_START = "last_user_start";
    private static final String ACTION_ALARM = "com.archmoba.colibri.RECOVERY_ALARM";
    private static final int REQUEST = 2801;
    private static final long RECOVERY_DELAY = 60 * 1000L;
    private static final long ROUTINE_DELAY = 5 * 60 * 1000L;

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean enabled(Context c) { return prefs(c).getBoolean(ACTIVE, false); }

    static void enable(Context c) {
        prefs(c).edit().putBoolean(ACTIVE, true)
                .putLong(USER_START, System.currentTimeMillis()).commit();
    }

    static void disable(Context c) {
        prefs(c).edit().putBoolean(ACTIVE, false).commit();
        AlarmManager alarms = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent pending = PendingIntent.getBroadcast(c, REQUEST,
                alarmIntent(c), PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
        if (pending != null) {
            if (alarms != null) alarms.cancel(pending);
            pending.cancel();
        }
    }

    private static Intent alarmIntent(Context c) {
        return new Intent(c, RecoveryReceiver.class).setAction(ACTION_ALARM);
    }

    static void schedule(Context c, boolean priority) {
        if (!enabled(c)) return;
        try {
            AlarmManager alarms = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (alarms == null) return;
            PendingIntent pending = PendingIntent.getBroadcast(c, REQUEST, alarmIntent(c),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            // ELAPSED_REALTIME no despierta al dispositivo. Android controla el plazo real.
            alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME,
                    SystemClock.elapsedRealtime() + (priority ? RECOVERY_DELAY : ROUTINE_DELAY), pending);
        } catch (RuntimeException error) {
            Log.w("ColibriRecovery", "No se pudo programar respaldo", error);
        }
    }

    static boolean userStopped(Context c) {
        if (Build.VERSION.SDK_INT < 30) return false;
        try {
            ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) return false;
            List<ApplicationExitInfo> exits = am.getHistoricalProcessExitReasons(null, 0, 8);
            long lastStart = prefs(c).getLong(USER_START, 0);
            for (ApplicationExitInfo exit : exits) {
                if (!c.getPackageName().equals(exit.getProcessName())) continue;
                // Solo el cierre más reciente del proceso y posterior a una activación.
                if (exit.getTimestamp() < lastStart) return false;
                if (exit.getReason() != ApplicationExitInfo.REASON_USER_REQUESTED) return false;
                // Antes de Android 14 también se emplea USER_REQUESTED al actualizar la app.
                // Excluir solamente una actualización inequívoca, no un cierre voluntario.
                String description = String.valueOf(exit.getDescription()).toLowerCase(java.util.Locale.ROOT);
                if (description.contains("package update") || description.contains("package replaced")) return false;
                RuntimeDiagnostics.event(c, "Android registró USER_REQUESTED: " + RuntimeDiagnostics.limit(description));
                return true;
            }
        } catch (RuntimeException error) {
            Log.w("ColibriRecovery", "Historial de cierres no disponible", error);
        }
        return false;
    }

    @Override public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (!ACTION_ALARM.equals(action) && !Intent.ACTION_BOOT_COMPLETED.equals(action)
                && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) return;
        if (!enabled(context)) return;
        RuntimeDiagnostics.event(context, "Respaldo recibido: " + action);
        if (!Settings.canDrawOverlays(context)) {
            disable(context);
            return;
        }
        PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        boolean locked = pm != null && !pm.isInteractive();
        // Si el servicio sigue vivo, comprobarlo sin volver a iniciar otro servicio.
        if (DockService.recoverExisting()) {
            schedule(context, locked);
            return;
        }
        if (userStopped(context)) {
            disable(context);
            return;
        }
        // Reprogramar primero: si Android deniega este inicio, queda otro intento.
        schedule(context, true);
        try {
            context.startForegroundService(new Intent(context, DockService.class)
                    .setAction(DockService.ACTION_RECOVER));
        } catch (RuntimeException error) {
            RuntimeDiagnostics.event(context, "Android denegó reinicio: " + error.getClass().getSimpleName());
            Log.w("ColibriRecovery", "Android no permitió recuperar el servicio", error);
        }
    }
}
