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
    private static final int REQUEST_BATTERY_EXEMPTION = 106;
    private static final int REQUEST_FOLDER = 107, REQUEST_ICON = 108;
    private boolean pendingDocument;
    private String pendingIcon;
    private boolean offeredFolder;
    private SettingsPanel panel;

    @Override public void onCreate(Bundle savedState) {
        super.onCreate(savedState);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        pendingDocument = savedState != null && savedState.getBoolean("pending_document");
        pendingIcon = savedState == null ? null : savedState.getString("pending_icon");
        offeredFolder = savedState != null && savedState.getBoolean("offered_folder");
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
        if (Intent.ACTION_SEND.equals(intent.getAction()) && Settings.canDrawOverlays(this)) {
            handleAction();
            return;
        }
        if (panel != null) {
            panel.refresh();
            panel.reveal(intent.getStringExtra("package"));
        } else if (Settings.canDrawOverlays(this)) {
            handleAction();
        }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("pending_document", pendingDocument);
        state.putString("pending_icon", pendingIcon);
        state.putBoolean("offered_folder", offeredFolder);
        state.putBoolean("panel_open", panel != null);
        if (panel != null) state.putString("search", panel.query());
        super.onSaveInstanceState(state);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_ICON || requestCode == REQUEST_FOLDER) {
            pendingDocument = false;
            String id = pendingIcon;
            pendingIcon = null;
            if (panel == null) showColibriSettings(null, "");
            if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
            panel.setBackupBusy(true);
            if (requestCode == REQUEST_ICON && id != null) {
                IconStore.importImage(this, id, data.getData(), (success, message) -> {
                    if (isFinishing() || isDestroyed()) return;
                    Toast.makeText(this, message, Toast.LENGTH_LONG).show();
                    if (panel != null) { panel.setBackupBusy(false); panel.refresh(); panel.reveal(id); }
                });
            } else if (requestCode == REQUEST_FOLDER) {
                ColibriBackup.attachFolder(this, data.getData(), data.getFlags(), (success, message) -> {
                    if (isFinishing() || isDestroyed()) return;
                    Toast.makeText(this, message, Toast.LENGTH_LONG).show();
                    if (panel != null) { panel.setBackupBusy(false); panel.reloadInstalled(); }
                    if (success && Settings.canDrawOverlays(this)) command(DockService.ACTION_HIDE);
                });
            } else panel.setBackupBusy(false);
        } else if (requestCode == REQUEST_EXPORT || requestCode == REQUEST_IMPORT) {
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
        } else if (requestCode == REQUEST_BATTERY_EXEMPTION) {
            RuntimeDiagnostics.event(this, "Ajustes de batería devueltos; exención=" + batteryExempt());
            if (panel == null) finish();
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
        if (!offeredFolder && !ColibriBackup.folderLinked(this)
                && !getPreferences(MODE_PRIVATE).getBoolean("folder_offer_v34", false)) {
            // La elección de una carpeta de copias es opcional y puede tardar.
            if (Intent.ACTION_MAIN.equals(action)) command(DockService.ACTION_REFRESH);
            offeredFolder = true;
            getPreferences(MODE_PRIVATE).edit().putBoolean("folder_offer_v34", true).apply();
            new AlertDialog.Builder(this)
                    .setTitle("Recupera o protege tu configuración")
                    .setMessage("Selecciona Documentos/COLIBRI si ya existe para recuperar tus accesos. Si aún no existe, selecciona Documentos o crea la carpeta COLIBRI desde el selector. La copia queda fuera de la aplicación y no se borra al desinstalar. Android pedirá autorizarla de nuevo después de reinstalar.")
                    .setPositiveButton("Vincular carpeta", (d, which) -> {
                        showColibriSettings(null, "");
                        chooseFolder();
                    })
                    .setNegativeButton("Ahora no", (d, which) -> handleAction())
                    .setOnCancelListener(d -> handleAction()).show();
            return;
        }
        if (Intent.ACTION_SEND.equals(action)) {
            String url = "", name = "";
            try {
                url = CustomLink.sharedUrl(getIntent().getCharSequenceExtra(Intent.EXTRA_TEXT));
                String subject = getIntent().getStringExtra(Intent.EXTRA_SUBJECT);
                if (subject != null && subject.length() <= 80) name = subject;
            } catch (RuntimeException ignored) {}
            showColibriSettings(null, "");
            if (url.isEmpty()) Toast.makeText(this, "Comparte un enlace http o https para añadirlo", Toast.LENGTH_LONG).show();
            else panel.showLinkEditor(null, url, name);
            return;
        }
        if (DockService.ACTION_SETTINGS.equals(action) || DockService.ACTION_ADD.equals(action)
                || DockService.ACTION_MANAGE.equals(action) || DockService.ACTION_REMOVE.equals(action)) {
            showColibriSettings(getIntent().getStringExtra("package"), "");
        } else {
            command(DockService.ACTION_REFRESH);
            if (!offerServiceNotification() && !offerBatteryExemption()) finish();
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
        if (requestCode == REQUEST_SERVICE_NOTIFICATIONS && panel == null
                && !offerBatteryExemption()) finish();
    }

    private boolean batteryExempt() {
        android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
        return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
    }

    private boolean offerBatteryExemption() {
        if (batteryExempt() || getPreferences(MODE_PRIVATE)
                .getBoolean("battery_offer_v29", false)) return false;
        getPreferences(MODE_PRIVATE).edit().putBoolean("battery_offer_v29", true).apply();
        new AlertDialog.Builder(this)
                .setTitle("Mantener COLIBRÍ activo")
                .setMessage("El flotante necesita seguir disponible en segundo plano. Puedes permitir que Android no optimice su batería. Esto puede aumentar el consumo; es opcional y reversible. Algunos teléfonos también requieren permitir el inicio automático y proteger COLIBRÍ en el administrador de energía del fabricante.")
                .setPositiveButton("Permitir", (d, which) -> requestBatteryExemption())
                .setNegativeButton("Ahora no", (d, which) -> finish())
                .setOnCancelListener(d -> finish())
                .show();
        return true;
    }

    private void requestBatteryExemption() {
        if (batteryExempt()) {
            Toast.makeText(this, "COLIBRÍ ya está excluido de la optimización de Android", Toast.LENGTH_SHORT).show();
            if (panel == null) finish();
            return;
        }
        try {
            startActivityForResult(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName())), REQUEST_BATTERY_EXEMPTION);
        } catch (RuntimeException error) {
            try { startActivityForResult(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
                    REQUEST_BATTERY_EXEMPTION); }
            catch (RuntimeException ignored) {
                openAppInfo();
                if (panel == null) finish();
            }
        }
    }

    void showPersistenceSettings() {
        android.app.NotificationManager nm = (android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        boolean notices = nm != null && nm.areNotificationsEnabled();
        String[] options = {
                batteryExempt() ? "Batería Android: excluida ✓ (ajustes)" : "Excluir optimización de batería",
                notices ? "Notificación del servicio: permitida ✓" : "Permitir notificaciones del servicio",
                "Ajustes de aplicación / segundo plano",
                "Diagnóstico local",
                "Prueba de respuesta (CPU activa 2 min)"
        };
        new AlertDialog.Builder(this)
                .setTitle("El flotante vuelve 2 s después de desbloquear")
                .setItems(options, (d, which) -> {
                    if (which == 0) {
                        if (batteryExempt()) openAppInfo();
                        else requestBatteryExemption();
                    } else if (which == 1) {
                        try {
                            startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
                        } catch (RuntimeException ignored) { openAppInfo(); }
                    } else if (which == 2) openAppInfo();
                    else if (which == 3) showDiagnostics();
                    else showWakeTest();
                })
                .setNegativeButton("Cerrar", null)
                .show();
    }

    private void showWakeTest() {
        new AlertDialog.Builder(this)
                .setTitle("Prueba temporal de respuesta")
                .setMessage("Mantiene la CPU activa durante un máximo de 120 segundos, sin encender la pantalla ni desactivar el bloqueo. Aumenta el consumo solo durante esta prueba y termina al detectar el desbloqueo o agotar el tiempo. No es un modo permanente.\n\nCierra el menú, bloquea el móvil 45–60 segundos y toca el colibrí al desbloquear. Luego copia el diagnóstico.")
                .setPositiveButton("Iniciar prueba", (dialog, which) -> {
                    if (DockService.startWakeTest()) {
                        Toast.makeText(this, "Prueba iniciada. Bloquea ahora el teléfono.", Toast.LENGTH_LONG).show();
                        closePanel();
                    } else {
                        Toast.makeText(this, "Activa el flotante y vuelve a intentar", Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void showDiagnostics() {
        final String report = RuntimeDiagnostics.report(this);
        new AlertDialog.Builder(this)
                .setTitle("Diagnóstico local · COLIBRÍ")
                .setMessage(report)
                .setPositiveButton("Copiar", (d, which) -> {
                    android.content.ClipboardManager clipboard = (android.content.ClipboardManager)
                            getSystemService(CLIPBOARD_SERVICE);
                    if (clipboard != null) {
                        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("COLIBRI diagnóstico", report));
                        Toast.makeText(this, "Diagnóstico copiado. Puedes pegarlo en el chat.", Toast.LENGTH_LONG).show();
                    }
                })
                .setNeutralButton("Ajustes de app", (d, which) -> openAppInfo())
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

    void chooseIcon(String id) {
        if (pendingDocument || id == null) return;
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            pendingIcon = id;
            pendingDocument = true;
            startActivityForResult(picker, REQUEST_ICON);
        } catch (RuntimeException error) {
            pendingIcon = null;
            pendingDocument = false;
            Toast.makeText(this, "No se pudo abrir la galería", Toast.LENGTH_LONG).show();
        }
    }

    void showFolderSettings() {
        boolean linked = ColibriBackup.folderLinked(this);
        AlertDialog.Builder dialog = new AlertDialog.Builder(this)
                .setTitle("Carpeta permanente")
                .setMessage((linked ? "Carpeta vinculada. " : "Aún no hay una carpeta autorizada. ")
                        + ColibriBackup.folderMessage(this)
                        + "\n\nSelecciona Documentos/COLIBRI o Documentos para crearla. Si contiene una copia válida, se restaurará y reemplazará la configuración actual. Los enlaces privados y las imágenes forman parte de la copia; protege esta carpeta.")
                .setPositiveButton(linked ? "Cambiar / recuperar carpeta" : "Vincular carpeta",
                        (d, which) -> chooseFolder())
                .setNegativeButton("Cerrar", null);
        if (linked) dialog.setNeutralButton("Guardar ahora", (d, which) -> {
            if (panel != null) panel.setBackupBusy(true);
            ColibriBackup.flushFolder(this, (ok, message) -> {
                if (isFinishing() || isDestroyed()) return;
                Toast.makeText(this, message, Toast.LENGTH_LONG).show();
                if (panel != null) { panel.setBackupBusy(false); panel.refreshFolder(); }
            });
        });
        dialog.show();
    }

    private void chooseFolder() {
        if (pendingDocument) return;
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        // Sugerir la ubicación pública sin dar por hecho que existe ni que está autorizada.
        if (Build.VERSION.SDK_INT >= 26) picker.putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI,
                Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADocuments"));
        try {
            pendingDocument = true;
            startActivityForResult(picker, REQUEST_FOLDER);
        } catch (RuntimeException error) {
            pendingDocument = false;
            Toast.makeText(this, "No se pudo abrir el selector de carpetas", Toast.LENGTH_LONG).show();
        }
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
        if (panel != null) {
            panel.refreshNotifications();
            panel.refreshFolder();
        }
    }
}
