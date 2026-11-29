package com.archmoba.colibri;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.WindowManager;
import android.widget.Toast;

/** Inicio rápido del flotante y panel interactivo único de configuración. */
public final class MainActivity extends Activity {
    private static final int REQUEST_OVERLAY = 101;
    private static final int REQUEST_NOTIFICATIONS = 102;
    private static final int REQUEST_EXPORT = 103;
    private static final int REQUEST_IMPORT = 104;
    private static final int REQUEST_SERVICE_NOTIFICATIONS = 105;
    private boolean pendingDocument;
    private SettingsPanel panel;

    @Override public void onCreate(Bundle savedState) {
        super.onCreate(savedState);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        pendingDocument = savedState != null && savedState.getBoolean("pending_document");
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            new AlertDialog.Builder(this)
                    .setTitle("Permitir botón flotante")
                    .setMessage("COLIBRÍ necesita permiso para mostrar su icono flotante y tus aplicaciones elegidas.")
                    .setPositiveButton("Conceder permiso", (d, which) -> {
                        try {
                            startActivityForResult(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:" + getPackageName())), REQUEST_OVERLAY);
                        } catch (Exception error) {
                            Toast.makeText(this, "Abre los ajustes de superposición de Android", Toast.LENGTH_LONG).show();
                            finish();
                        }
                    })
                    .setNegativeButton("Cancelar", (d, which) -> finish())
                    .setOnCancelListener(d -> finish())
                    .show();
        } else if (savedState != null && savedState.getBoolean("panel_open")) {
            showColibriSettings(null, savedState.getString("search", ""));
        } else if (!pendingDocument) {
            handleAction();
        }
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (panel != null) {
            panel.refresh();
            panel.reveal(intent.getStringExtra("package"));
        } else if (Settings.canDrawOverlays(this)) {
            handleAction();
        }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("pending_document", pendingDocument);
        state.putBoolean("panel_open", panel != null);
        if (panel != null) state.putString("search", panel.query());
        super.onSaveInstanceState(state);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_EXPORT || requestCode == REQUEST_IMPORT) {
            pendingDocument = false;
            if (panel == null) showColibriSettings(null, "");
            if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
            boolean importing = requestCode == REQUEST_IMPORT;
            panel.setBackupBusy(true);
            ColibriBackup.transfer(this, data.getData(), data.getFlags(), importing,
                    (success, message) -> {
                        if (isFinishing() || isDestroyed()) return;
                        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
                        if (panel != null) {
                            panel.setBackupBusy(false);
                            panel.reloadInstalled();
                        }
                        if (success && Settings.canDrawOverlays(this)) command(DockService.ACTION_HIDE);
                    });
        } else if (requestCode == REQUEST_NOTIFICATIONS) {
            if (panel != null) panel.refreshNotifications();
        } else if (requestCode == REQUEST_OVERLAY) {
            if (Settings.canDrawOverlays(this)) handleAction();
            else {
                Toast.makeText(this, "Se necesita el permiso para mostrar el colibrí flotante",
                        Toast.LENGTH_LONG).show();
                finish();
            }
        }
    }

    private void handleAction() {
        String action = getIntent().getAction();
        if (DockService.ACTION_SETTINGS.equals(action) || DockService.ACTION_ADD.equals(action)
                || DockService.ACTION_MANAGE.equals(action) || DockService.ACTION_REMOVE.equals(action)) {
            showColibriSettings(getIntent().getStringExtra("package"), "");
        } else {
            command(DockService.ACTION_REFRESH);
            if (!offerServiceNotification()) finish();
        }
    }

    private boolean offerServiceNotification() {
        if (Build.VERSION.SDK_INT < 33 || checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                == android.content.pm.PackageManager.PERMISSION_GRANTED
                || getPreferences(MODE_PRIVATE).getBoolean("service_notification_offered", false)) return false;
        getPreferences(MODE_PRIVATE).edit().putBoolean("service_notification_offered", true).apply();
        requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},
                REQUEST_SERVICE_NOTIFICATIONS);
        return true;
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == REQUEST_SERVICE_NOTIFICATIONS && panel == null) finish();
    }

    void showPersistenceSettings() {
        android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
        boolean exempt = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        android.app.NotificationManager nm = (android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        boolean notices = nm != null && nm.areNotificationsEnabled();
        new AlertDialog.Builder(this)
                .setTitle("Permanencia del flotante")
                .setMessage("Optimización de batería: " + (exempt ? "Sin restricciones del sistema" : "Activa o administrada por Android")
                        + "\nNotificación del servicio: " + (notices ? "Permitida" : "No permitida")
                        + "\n\nPara evitar cierres del fabricante, permite la ejecución en segundo plano y selecciona batería sin restricciones para COLIBRÍ. El flotante se oculta en la pantalla bloqueada y trata de regresar al desbloquear. No se puede garantizar la recuperación tras una detención forzada.")
                .setPositiveButton("Batería", (d, which) -> {
                    try { startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); }
                    catch (Exception error) { openAppInfo(); }
                })
                .setNeutralButton("Notificación", (d, which) -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
                    } catch (Exception error) { openAppInfo(); }
                })
                .setNegativeButton("Cerrar", null)
                .show();
    }

    private void openAppInfo() {
        try { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + getPackageName()))); }
        catch (Exception ignored) {}
    }

    private void command(String action) {
        Intent intent = new Intent(this, DockService.class).setAction(action);
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent);
            else startService(intent);
        } catch (RuntimeException error) {
            Toast.makeText(this, "Abre COLIBRÍ para iniciar el flotante", Toast.LENGTH_SHORT).show();
        }
    }

    private void showColibriSettings(String focusPackage, String query) {
        command(DockService.ACTION_HIDE);
        getWindow().setStatusBarColor(SettingsPanel.BG);
        getWindow().setNavigationBarColor(SettingsPanel.BG);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        if (panel == null) {
            panel = new SettingsPanel(this);
            setContentView(panel);
            panel.setQuery(query);
        }
        panel.refresh();
        panel.reveal(focusPackage);
    }

    void closePanel() {
        if (Settings.canDrawOverlays(this)) command(DockService.ACTION_REFRESH);
        finish();
    }

    @Override public void onBackPressed() {
        if (panel != null) closePanel();
        else super.onBackPressed();
    }

    void chooseBackup(boolean importing) {
        if (pendingDocument) return;
        Intent document = new Intent(importing ? Intent.ACTION_OPEN_DOCUMENT
                : Intent.ACTION_CREATE_DOCUMENT);
        document.addCategory(Intent.CATEGORY_OPENABLE);
        document.setType(importing ? "*/*" : "application/json");
        document.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        if (!importing) document.putExtra(Intent.EXTRA_TITLE, "COLIBRI-config.json");
        try {
            pendingDocument = true;
            startActivityForResult(document, importing ? REQUEST_IMPORT : REQUEST_EXPORT);
        } catch (Exception error) {
            pendingDocument = false;
            Toast.makeText(this, "No se pudo abrir el selector de archivos", Toast.LENGTH_LONG).show();
        }
    }

    boolean hasListenerAccess() {
        android.app.NotificationManager manager = (android.app.NotificationManager)
                getSystemService(NOTIFICATION_SERVICE);
        return Build.VERSION.SDK_INT >= 27 && manager != null
                && manager.isNotificationListenerAccessGranted(
                new android.content.ComponentName(this, OrbitNotificationListener.class));
    }

    void showNotificationSettings() {
        new AlertDialog.Builder(this)
                .setTitle("Punto verde automático")
                .setMessage("El acceso a notificaciones es opcional y puede revelar información sensible. COLIBRÍ solo utiliza la aplicación y la fecha de publicación, no el texto.")
                .setPositiveButton("Configurar", (d, which) -> {
                    try {
                        startActivityForResult(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
                                REQUEST_NOTIFICATIONS);
                    } catch (Exception error) {
                        Toast.makeText(this, "No se pudo abrir este ajuste", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    @Override protected void onResume() {
        super.onResume();
        if (panel != null) panel.refreshNotifications();
    }
}
