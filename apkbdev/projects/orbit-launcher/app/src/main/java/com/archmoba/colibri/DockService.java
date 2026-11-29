package com.archmoba.colibri;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.view.Display;
import android.os.SystemClock;
import android.os.Build;
import android.os.IBinder;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.PowerManager;
import android.app.KeyguardManager;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.ViewConfiguration;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;

/** COLIBRÍ: botón flotante plegable y servicio de primer plano. */
public final class DockService extends Service {
    static final String ACTION_ADD = "com.archmoba.colibri.ADD";
    static final String ACTION_SETTINGS = "com.archmoba.colibri.SETTINGS";
    static final String ACTION_REMOVE = "com.archmoba.colibri.REMOVE";
    static final String ACTION_MANAGE = "com.archmoba.colibri.MANAGE";
    static final String ACTION_REFRESH = "com.archmoba.colibri.REFRESH";
    static final String ACTION_HIDE = "com.archmoba.colibri.HIDE";
    static final String ACTION_STOP = "com.archmoba.colibri.STOP";
    static final String ACTION_RECOVER = "com.archmoba.colibri.RECOVER_SERVICE";
    private static DockService instance;

    private WindowManager manager;
    private LinearLayout dock;
    private LinearLayout dockPanel;
    private FrameLayout dockHandle;
    private ImageView dockBird;
    private WindowManager.LayoutParams dockParams;
    private int dockAnchorOffset;
    private boolean geometryDirty;
    private boolean stopped;
    private DockMotion motion;
    private boolean screenReceiverRegistered;
    private boolean badgeReceiverRegistered;
    private DisplayManager displayManager;
    private PowerManager powerManager;
    private KeyguardManager keyguardManager;
    private boolean sleeping;
    private boolean touchInProgress;
    private boolean wakeMaintenancePending;
    private long lastWakeUptime = -1L;
    private long firstTouchUptime = -1L;
    private static final String POSITION_PREFS = DockPosition.PREFS;
    private static final String OFFSET_KEY = DockPosition.LEGACY_Y;
    private boolean expanded;
    private static final long HEALTH_INTERVAL_MS = 15000L;
    private static final long RETRY_INTERVAL_MS = 3000L;
    // Handler usa uptime: no despierta la CPU, pero al volver queda poca espera pendiente.
    private static final long LOCKED_HEALTH_INTERVAL_MS = 750L;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private int wakeChecks;
    private HandlerThread stateThread;
    private Handler stateHandler;
    private boolean probeInFlight, probeAgain;
    private long stateEpoch;
    private PowerManager.WakeLock diagnosticWakeLock;
    private boolean testSawScreenOff;
    private long screenOffElapsed = -1L, screenOffUptime = -1L;

    // El receptor de recuperación se ejecuta en el mismo hilo principal.
    static boolean recoverExisting() {
        DockService running = instance;
        if (running == null || running.stopped) return false;
        running.healthCheck.run();
        return true;
    }

    static String status() {
        DockService running = instance;
        if (running == null || running.stopped) return "Servicio no activo";
        View window = running.dock;
        return "PID " + android.os.Process.myPid()
                + "; servicio activo; pantalla " + (running.isScreenInteractive() ? "encendida" : "apagada")
                + "; bloqueo " + (running.isDeviceUnlocked() ? "no" : "sí")
                + "; reposo interno " + running.sleeping
                + "; flotante " + (window != null && window.isAttachedToWindow() ? "adjunto" : "ausente")
                + "; visible " + (window != null && window.getWindowVisibility() == View.VISIBLE)
                + "; mostrado " + (window != null && window.isShown());
    }

    static boolean startWakeTest() {
        DockService running = instance;
        if (running == null || running.stopped || running.powerManager == null) return false;
        return running.armWakeTest();
    }

    static String wakeTestStatus() {
        DockService running = instance;
        return running != null && running.diagnosticWakeLock != null
                && running.diagnosticWakeLock.isHeld() ? "Activa (máximo 120 s)" : "Inactiva";
    }

    private boolean armWakeTest() {
        releaseWakeTest(null);
        try {
            diagnosticWakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,
                    getPackageName() + ":diagnostic_wake_test");
            diagnosticWakeLock.setReferenceCounted(false);
            testSawScreenOff = false;
            diagnosticWakeLock.acquire(120000L);
            RuntimeDiagnostics.event(this, "Prueba CPU iniciada; límite 120 s, sin encender pantalla");
            return true;
        } catch (RuntimeException error) {
            releaseWakeTest(null);
            RuntimeDiagnostics.event(this, "Prueba CPU no disponible: " + error.getClass().getSimpleName());
            return false;
        }
    }

    private void releaseWakeTest(String why) {
        if (diagnosticWakeLock != null) {
            boolean held = diagnosticWakeLock.isHeld();
            try { if (held) diagnosticWakeLock.release(); }
            catch (RuntimeException ignored) {}
            diagnosticWakeLock = null;
            if (why != null) RuntimeDiagnostics.event(this, "Prueba CPU finalizada: " + why
                    + (held ? " (liberada)" : " (ya vencida)"));
        }
        testSawScreenOff = false;
    }

    /** Mantener el mismo token de ventana durante el bloqueo: no crear una
     * superposición nueva hasta que sea necesario. La interfaz de bloqueo
     * del sistema tiene prioridad; nunca se solicita mostrar sobre ella. */
    private void suspendDock() {
        if (!sleeping || screenOffElapsed < 0L) {
            screenOffElapsed = SystemClock.elapsedRealtime();
            screenOffUptime = SystemClock.uptimeMillis();
            stateEpoch++;
        }
        if (diagnosticWakeLock != null) testSawScreenOff = true;
        sleeping = true;
        expanded = false;
        touchInProgress = false;
        wakeMaintenancePending = false;
        mainHandler.removeCallbacks(wakeMaintenance);
        mainHandler.removeCallbacks(checkUnlock);
        if (motion != null) motion.stop();
        badgeViews.clear();
        if (dock != null && dockHandle != null) {
            dockHandle.cancelLongPress();
            dockHandle.setPressed(false);
            dockHandle.setContentDescription("Desplegar aplicaciones");
        }
        if (dock != null && dockPanel != null && dockPanel.getParent() == dock) {
            dock.removeView(dockPanel);
            if (dockParams != null) {
                dockParams.y += dockAnchorOffset;
                try { manager.updateViewLayout(dock, dockParams); }
                catch (RuntimeException error) {
                    RuntimeDiagnostics.event(this, "Error al plegar en reposo: " + error.getClass().getSimpleName());
                    geometryDirty = true;
                }
            }
        }
        dockAnchorOffset = 0;
    }

    /**
     * Ruta rápida al despertar: solo cambia el estado. Nunca retira una
     * ventana sana, sincroniza avisos ni reinicia sensores antes de un toque.
     */
    private void markAwake() {
        if (!sleeping) return;
        sleeping = false;
        stateEpoch++;
        wakeChecks = 0;
        lastWakeUptime = SystemClock.uptimeMillis();
        if (screenOffElapsed >= 0L) {
            long total = SystemClock.elapsedRealtime() - screenOffElapsed;
            long active = lastWakeUptime - screenOffUptime;
            RuntimeDiagnostics.event(this, "Intervalo de bloqueo: total " + total
                    + " ms; uptime " + active + " ms; suspensión CPU aprox "
                    + Math.max(0L, total-active) + " ms; prueba CPU "
                    + (diagnosticWakeLock != null && diagnosticWakeLock.isHeld() ? "activa" : "no activa"));
            screenOffElapsed = -1L;
        }
        if (testSawScreenOff) releaseWakeTest("desbloqueo");
        firstTouchUptime = -1L;
        wakeMaintenancePending = true;
        mainHandler.removeCallbacks(checkUnlock);
        RuntimeDiagnostics.event(this, "Desbloqueo confirmado; interacción disponible");
        scheduleWakeMaintenance();
    }

    private void scheduleWakeMaintenance() {
        mainHandler.removeCallbacks(wakeMaintenance);
        if (wakeMaintenancePending && !stopped)
            mainHandler.postDelayed(wakeMaintenance, 300L);
    }

    private final Runnable wakeMaintenance = new Runnable() {
        @Override public void run() {
            if (!wakeMaintenancePending || stopped || sleeping) return;
            if (!isDeviceUnlocked()) return;
            if (touchInProgress) {
                scheduleWakeMaintenance();
                return;
            }
            wakeMaintenancePending = false;
            if (geometryDirty || dock == null || !dock.isAttachedToWindow()) {
                renderDock();
            } else if (!expanded && dockBird != null) {
                try { motion.start(java.util.Collections.singletonList(dockBird)); }
                catch (RuntimeException error) {
                    Log.w("ColibriDock", "Sensor no disponible al despertar", error);
                }
            }
            // Sin consultar las notificaciones en la ruta de entrada táctil.
            mainHandler.postDelayed(() -> {
                if (stopped || sleeping || !isDeviceUnlocked()) return;
                try { OrbitNotificationListener.scanOnUnlock(DockService.this); }
                catch (RuntimeException error) {
                    Log.w("ColibriDock", "No se pudieron actualizar avisos", error);
                }
            }, 600L);
            RuntimeDiagnostics.event(DockService.this, "Mantenimiento posterior al desbloqueo");
        }
    };

    private void restoreWhenUnlocked() {
        if (!isDeviceUnlocked()) return;
        restoreKnownUnlocked();
    }

    private void restoreKnownUnlocked() {
        markAwake();
        if (!touchInProgress && (geometryDirty || dock == null || !dock.isAttachedToWindow())) {
            renderDock();
        }
        // No reconstruir una ventana adjunta por un estado temporal de visibilidad.
        // Android puede estar ocultándola para una pantalla protegida.
    }

    private void signalWake(String source) {
        if (stopped) return;
        if (sleeping) {
            RuntimeDiagnostics.event(this, source + ": señal de recuperación");
            scheduleUnlockCheck();
        }
        scheduleHealthCheck(sleeping ? 100L : HEALTH_INTERVAL_MS);
    }

    private final DisplayManager.DisplayListener displayListener = new DisplayManager.DisplayListener() {
        @Override public void onDisplayAdded(int id) {}
        @Override public void onDisplayRemoved(int id) {}
        @Override public void onDisplayChanged(int id) {
            if (stopped || id != Display.DEFAULT_DISPLAY || displayManager == null) return;
            Display screen = displayManager.getDisplay(id);
            if (screen == null) return;
            if (screen.getState() == Display.STATE_ON && isScreenInteractive()) {
                if (sleeping) signalWake("DISPLAY_ON");
            } else if (!isScreenInteractive() && !sleeping) {
                suspendDock();
                scheduleHealthCheck(LOCKED_HEALTH_INTERVAL_MS);
                RecoveryReceiver.schedule(DockService.this, true);
            }
        }
    };

    /**
     * Las consultas de PowerManager, KeyguardManager y AppOps son llamadas
     * al sistema. El sondeo de mantenimiento no puede bloquear el hilo táctil.
     * Un único sondeo pendiente y una época descartan respuestas anteriores.
     */
    private void requestStateProbe() {
        if (stopped || stateHandler == null) return;
        if (probeInFlight) {
            probeAgain = true;
            return;
        }
        probeInFlight = true;
        final long epoch = stateEpoch;
        final long queued = SystemClock.uptimeMillis();
        final boolean sent = stateHandler.post(() -> {
            final long began = SystemClock.uptimeMillis();
            boolean screen = false, unlocked = false, allowed = true, valid = false;
            try {
                screen = isScreenInteractive();
                unlocked = screen && (keyguardManager == null || !keyguardManager.isKeyguardLocked());
                allowed = android.provider.Settings.canDrawOverlays(DockService.this);
                valid = true;
            } catch (RuntimeException error) {
                RuntimeDiagnostics.event(DockService.this, "Error consulta de estado: " + error.getClass().getSimpleName());
            }
            final long finished = SystemClock.uptimeMillis();
            final boolean ready = valid, visibleScreen = screen, open = unlocked, permission = allowed;
            mainHandler.post(() -> {
                probeInFlight = false;
                boolean repeat = probeAgain;
                probeAgain = false;
                if (stopped) return;
                long delivered = SystemClock.uptimeMillis() - finished;
                if (finished-began >= 250L || began-queued >= 500L || delivered >= 500L) {
                    RuntimeDiagnostics.event(DockService.this, "Sondeo: espera worker " + (began-queued)
                            + " ms; consulta sistema " + (finished-began) + " ms; entrega a UI " + delivered + " ms");
                }
                if (epoch == stateEpoch && ready) {
                    if (!permission) {
                        RecoveryReceiver.disable(DockService.this);
                        stopped = true;
                        stopSelf();
                        return;
                    }
                    if (open) {
                        restoreKnownUnlocked();
                    } else if (!sleeping || expanded) {
                        suspendDock();
                    }
                    if (!visibleScreen && diagnosticWakeLock != null) testSawScreenOff = true;
                }
                if (repeat || epoch != stateEpoch) {
                    scheduleHealthCheck(100L);
                } else {
                    scheduleHealthCheck(sleeping
                            ? (visibleScreen ? 250L : LOCKED_HEALTH_INTERVAL_MS)
                            : dock == null ? RETRY_INTERVAL_MS : HEALTH_INTERVAL_MS);
                }
            });
        });
        if (!sent) probeInFlight = false;
    }

    private final Runnable healthCheck = this::requestStateProbe;
    private final Runnable checkUnlock = this::requestStateProbe;
    private final Map<String, View> badgeViews = new HashMap<>();

    /**
     * Los broadcasts de pantalla NO se declaran en el manifest:
     * se escuchan dinamicamente durante la vida del servicio.
     */
    private final BroadcastReceiver screenStateReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (intent == null) return;
            String action = intent.getAction();
            if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                RuntimeDiagnostics.event(DockService.this, "SCREEN_OFF: conservar ventana; detener sensor");
                // La señal de apagado pliega sin esperar una consulta Binder.
                suspendDock();
                // Handler usa uptime y no despierta al equipo: queda pendiente al despertar.
                scheduleHealthCheck(LOCKED_HEALTH_INTERVAL_MS);
                RecoveryReceiver.schedule(DockService.this, true);
            } else if (Intent.ACTION_USER_PRESENT.equals(action)) {
                signalWake("USER_PRESENT");
            } else if (Intent.ACTION_SCREEN_ON.equals(action)) {
                signalWake("SCREEN_ON");
            }
        }
    };

    private final BroadcastReceiver badgeReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (intent != null && NotificationBadgeStore.ACTION_CHANGED.equals(intent.getAction())
                    && !sleeping && !stopped) refreshBadges();
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        RuntimeDiagnostics.event(this, "Servicio creado (PID " + android.os.Process.myPid() + ")");
        manager = (WindowManager) getSystemService(WINDOW_SERVICE);
        powerManager = (PowerManager) getSystemService(POWER_SERVICE);
        keyguardManager = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        displayManager = (DisplayManager) getSystemService(DISPLAY_SERVICE);
        motion = new DockMotion(this);
        stateThread = new HandlerThread("ColibriState", android.os.Process.THREAD_PRIORITY_DEFAULT);
        stateThread.start();
        stateHandler = new Handler(stateThread.getLooper());

        IntentFilter screenEvents = new IntentFilter();
        screenEvents.addAction(Intent.ACTION_SCREEN_OFF);
        screenEvents.addAction(Intent.ACTION_SCREEN_ON);
        screenEvents.addAction(Intent.ACTION_USER_PRESENT);
        // Solo acciones de pantalla protegidas del sistema; separar los
        // avisos internos para no exponer la recepción de eventos propios.
        IntentFilter badgeEvents = new IntentFilter(NotificationBadgeStore.ACTION_CHANGED);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(screenStateReceiver, screenEvents, Context.RECEIVER_EXPORTED);
            screenReceiverRegistered = true;
            registerReceiver(badgeReceiver, badgeEvents, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(screenStateReceiver, screenEvents);
            screenReceiverRegistered = true;
            registerReceiver(badgeReceiver, badgeEvents);
        }
        badgeReceiverRegistered = true;
        if (displayManager != null) {
            try { displayManager.registerDisplayListener(displayListener, mainHandler); }
            catch (RuntimeException error) { Log.w("ColibriDock", "DisplayListener no disponible", error); }
        }

        sleeping = !isDeviceUnlocked();
        startNotification();
        instance = this;
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_RECOVER : intent.getAction();
        RuntimeDiagnostics.event(this, "Inicio: " + (intent == null ? "START_STICKY" : String.valueOf(action)));
        if (ACTION_STOP.equals(action)) {
            RecoveryReceiver.disable(this);
            stopped = true;
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!android.provider.Settings.canDrawOverlays(this)) {
            RecoveryReceiver.disable(this);
            stopped = true;
            stopSelf();
            return START_NOT_STICKY;
        }
        boolean automatic = ACTION_RECOVER.equals(action) || action == null;
        if (automatic) {
            if (!RecoveryReceiver.enabled(this) || RecoveryReceiver.userStopped(this)) {
                RuntimeDiagnostics.event(this, "Reinicio automático no autorizado o detención registrada por Android");
                RecoveryReceiver.disable(this);
                stopped = true;
                stopSelf();
                return START_NOT_STICKY;
            }
        } else {
            RecoveryReceiver.enable(this);
        }
        stopped = false;
        if (ACTION_HIDE.equals(action)) expanded = false;
        if (isDeviceUnlocked()) {
            if (automatic) restoreWhenUnlocked();
            else {
                sleeping = false;
                renderDock();
            }
        } else {
            suspendDock();
            if (isScreenInteractive()) scheduleUnlockCheck();
        }
        RecoveryReceiver.schedule(this, !isDeviceUnlocked());
        scheduleHealthCheck(sleeping ? LOCKED_HEALTH_INTERVAL_MS : dock == null ? RETRY_INTERVAL_MS : HEALTH_INTERVAL_MS);
        return START_STICKY;
    }

    private void startNotification() {
        NotificationManager notifications = (NotificationManager)
                getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            notifications.createNotificationChannel(new NotificationChannel(
                    "orbit_right_dock", "COLIBRÍ flotante",
                    NotificationManager.IMPORTANCE_LOW));
        }
        Intent stop = new Intent(this, DockService.class).setAction(ACTION_STOP);
        PendingIntent stopAction = PendingIntent.getService(this, 123, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent open = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent openAction = PendingIntent.getActivity(this, 124, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, "orbit_right_dock")
                : new Notification.Builder(this);
        if (Build.VERSION.SDK_INT >= 31)
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        Notification notification = builder
                .setSmallIcon(android.R.drawable.ic_menu_add)
                .setContentTitle("COLIBRÍ")
                .setContentText("Colibrí flotante activo · toca para abrir los accesos")
                .setContentIntent(openAction)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel,
                        "Detener", stopAction)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .build();
        startForeground(2001, notification);
    }

    private boolean isScreenInteractive() {
        return powerManager == null || powerManager.isInteractive();
    }

    private boolean isDeviceUnlocked() {
        return isScreenInteractive() && (keyguardManager == null || !keyguardManager.isKeyguardLocked());
    }

    private void scheduleUnlockCheck() {
        mainHandler.removeCallbacks(checkUnlock);
        wakeChecks = 0;
        mainHandler.post(checkUnlock);
    }

    private void scheduleHealthCheck(long delay) {
        mainHandler.removeCallbacks(healthCheck);
        if (!stopped) mainHandler.postDelayed(healthCheck, delay);
    }

    private void renderDock() {
        if (stopped || !android.provider.Settings.canDrawOverlays(this)) return;
        if (!isDeviceUnlocked()) {
            suspendDock();
            return;
        }
        sleeping = false;
        geometryDirty = false;
        removeDock();
        try {
            buildDock();
            RuntimeDiagnostics.event(this, "Ventana flotante adjunta");
        } catch (RuntimeException error) {
            RuntimeDiagnostics.event(this, "Error de ventana: " + error.getClass().getSimpleName());
            Log.w("ColibriDock", "No se pudo mostrar el dock; se reintentará", error);
            removeDock();
            scheduleHealthCheck(RETRY_INTERVAL_MS);
        }
    }

    private void buildDock() {

        List<String> selected = expanded ? AppStore.selected(this) : java.util.Collections.emptyList();
        LinearLayout root = new LinearLayout(this) {
            private boolean acceptedGesture;

            @Override public boolean dispatchTouchEvent(MotionEvent event) {
                final int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    final long entered = SystemClock.uptimeMillis();
                    final long inputDelay = Math.max(0L, entered-event.getEventTime());
                    acceptedGesture = isDeviceUnlocked();
                    final long lockQuery = SystemClock.uptimeMillis()-entered;
                    if (sleeping || inputDelay >= 250L || lockQuery >= 100L) {
                        RuntimeDiagnostics.event(DockService.this, "Entrada táctil: entrega " + inputDelay
                                + " ms; comprobación bloqueo " + lockQuery + " ms; autorizado=" + acceptedGesture);
                    }
                    if (!acceptedGesture) {
                        RuntimeDiagnostics.event(DockService.this, "Toque recibido con bloqueo activo; descartado");
                        return true;
                    }
                    touchInProgress = true;
                    // No llamar a restoreWhenUnlocked(): podría retirar la
                    // ventana durante ACTION_DOWN y perder todo el gesto.
                    markAwake();
                    if (firstTouchUptime < 0L && lastWakeUptime >= 0L) {
                        firstTouchUptime = SystemClock.uptimeMillis();
                        RuntimeDiagnostics.event(DockService.this, "Primer toque: "
                                + (firstTouchUptime-lastWakeUptime) + " ms desde detección; entrega real "
                                + inputDelay + " ms; verificación " + lockQuery + " ms");
                    }
                    scheduleHealthCheck(HEALTH_INTERVAL_MS);
                }
                if (!acceptedGesture) return true;
                try {
                    return super.dispatchTouchEvent(event);
                } finally {
                    if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                        acceptedGesture = false;
                        touchInProgress = false;
                        if (wakeMaintenancePending) scheduleWakeMaintenance();
                    }
                }
            }

            @Override protected void onWindowVisibilityChanged(int visibility) {
                super.onWindowVisibilityChanged(visibility);
                if (dock == this) {
                    RuntimeDiagnostics.event(DockService.this,
                            "Visibilidad de ventana: " + (visibility == View.VISIBLE ? "VISIBLE" : "OCULTA " + visibility));
                    if (visibility == View.VISIBLE && sleeping) mainHandler.post(() -> signalWake("WINDOW_VISIBLE"));
                }
            }
        };
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        // Sin fondo de barra: flotan solamente los iconos que el usuario eligio.
        root.setBackgroundColor(Color.TRANSPARENT);

        // Mantener el tamaño de los iconos, con menos separación para ver más.
        final int step = OrbitUtil.dp(this, 52);
        // Panel más pegado al borde derecho: iconos 48 dp en una columna de 50 dp.
        final int width = OrbitUtil.dp(this, 56);
        final int bubbleSize = OrbitUtil.dp(this, 56);
        final int gap = OrbitUtil.dp(this, 4);
        final int margin = 0; // Toda la superficie utilizable, incluidos sus bordes.
        final List<View> rotateTargets = new ArrayList<>();
        LinearLayout icons = new LinearLayout(this);
        icons.setOrientation(LinearLayout.VERTICAL);
        icons.setGravity(Gravity.CENTER_HORIZONTAL);
        // El icono original es el ancla: toque para alternar, arrastre para mover.
        // El ancla conserva una zona tactil fija; solo gira el ave transparente.
        FrameLayout handle = new FrameLayout(this);
        ImageView bird = new ImageView(this);
        bird.setImageResource(R.drawable.colibri_floating);
        bird.setScaleType(ImageView.ScaleType.FIT_CENTER);
        bird.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        // Mismo círculo de vidrio semitransparente que los accesos.
        // La opacidad se aplica solo al fondo: el PNG conserva su brillo.
        GradientDrawable glass = OrbitUtil.bubble(this, false);
        glass.setAlpha(Math.round(255 * 0.55f));
        handle.setBackground(glass);
        handle.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
        handle.setClipToOutline(true);
        FrameLayout.LayoutParams birdParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT,
                Gravity.CENTER);
        int birdInset = OrbitUtil.dp(this, 8);
        birdParams.setMargins(birdInset, birdInset, birdInset, birdInset);
        handle.addView(bird, birdParams);
        rotateTargets.add(bird);
        handle.setContentDescription(expanded ? "Plegar aplicaciones" : "Desplegar aplicaciones");
        handle.setOnClickListener(v -> {
            if (!isDeviceUnlocked()) {
                RuntimeDiagnostics.event(this, "Clic descartado: bloqueo activo");
                return;
            }
            long started = SystemClock.uptimeMillis();
            expanded = !expanded;
            renderDock();
            RuntimeDiagnostics.event(this, "Clic del colibrí: " + (SystemClock.uptimeMillis()-started)
                    + " ms; " + (expanded ? "desplegado" : "plegado"));
        });
        handle.setOnLongClickListener(v -> {
            if (!isDeviceUnlocked()) return true;
            openPicker(ACTION_SETTINGS, null);
            return true;
        });
        LinearLayout.LayoutParams handleParams = new LinearLayout.LayoutParams(bubbleSize, bubbleSize);

        // Ancla estable al plegar/desplegar, adaptada a la orientación.
        DisplayMetrics bounds = new DisplayMetrics();
        manager.getDefaultDisplay().getMetrics(bounds);
        final int screenHeight = bounds.heightPixels;
        final int screenWidth = bounds.widthPixels;
        final int maxX = Math.max(margin, screenWidth - bubbleSize - margin);
        final int maxAnchorY = Math.max(margin, screenHeight - bubbleSize - margin);
        final android.content.SharedPreferences positionPrefs =
                getSharedPreferences(POSITION_PREFS, MODE_PRIVATE);
        final int legacyTop = (screenHeight - bubbleSize) / 2 - step
                + Math.round(positionPrefs.getInt(OFFSET_KEY, 0)
                    * getResources().getDisplayMetrics().density);
        final int anchorLeft = DockPosition.pixel(
                positionPrefs.getFloat(DockPosition.X, 1f), margin, maxX);
        final int anchorTop = DockPosition.pixel(
                positionPrefs.getFloat(DockPosition.Y,
                    DockPosition.fraction(legacyTop, margin, maxAnchorY)), margin, maxAnchorY);
        final int above = Math.max(0, anchorTop - margin - gap);
        final int below = Math.max(0, screenHeight - anchorTop - bubbleSize - margin - gap);
        final boolean panelAbove = above > below;
        final int availableHeight = Math.max(0, panelAbove ? above : below);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        int panelHeight = 0;

        int visible = 0;
        for (String pkg : selected) {
            CustomLink link = CustomLink.read(pkg);
            if (link == null && getPackageManager().getLaunchIntentForPackage(pkg) == null) continue;
            ImageView icon = new ImageView(this);
            try {
                android.graphics.drawable.Drawable custom = IconStore.drawable(this, pkg);
                icon.setImageDrawable(custom != null ? custom : link != null ? link.drawable(this)
                        : getPackageManager().getApplicationIcon(pkg));
            } catch (Exception ignored) {
                continue;
            }
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            icon.setContentDescription(AppStore.label(this, pkg));
            int inset = OrbitUtil.dp(this, 8);
            icon.setPadding(inset, inset, inset, inset);
            icon.setBackground(OrbitUtil.bubble(this, false));
            // Recortar siempre el contenido de la imagen al contorno circular.
            icon.setClipToOutline(true);
            // Al 55% se atenúan juntos icono, fondo circular y borde.
            icon.setAlpha(0.55f);
            icon.setElevation(OrbitUtil.dp(this, 4));
            LinearLayout.LayoutParams item = new LinearLayout.LayoutParams(
                    OrbitUtil.dp(this, 48), OrbitUtil.dp(this, 48));
            item.setMargins(0, OrbitUtil.dp(this, 2), 0, OrbitUtil.dp(this, 2));
            // El punto verde queda fijo sobre el icono que responde al giro.
            FrameLayout wrapper = new FrameLayout(this);
            wrapper.addView(icon, new FrameLayout.LayoutParams(-1, -1));
            View dot = new View(this);
            GradientDrawable green = new GradientDrawable();
            green.setShape(GradientDrawable.OVAL);
            green.setColor(Color.rgb(28, 235, 66));
            green.setStroke(OrbitUtil.dp(this, 1.5f), Color.WHITE);
            dot.setBackground(green);
            dot.setElevation(OrbitUtil.dp(this, 5));
            dot.setVisibility(link == null && NotificationBadgeStore.pending(this, pkg)
                    ? View.VISIBLE : View.GONE);
            if (link == null) badgeViews.put(pkg, dot);
            FrameLayout.LayoutParams dotParams = new FrameLayout.LayoutParams(
                    OrbitUtil.dp(this, 13), OrbitUtil.dp(this, 13),
                    Gravity.RIGHT | Gravity.TOP);
            wrapper.addView(dot, dotParams);
            icons.addView(wrapper, item);
            rotateTargets.add(icon);
            wrapper.setOnClickListener(v -> {
                if (!isDeviceUnlocked()) return;
                if (link == null) NotificationBadgeStore.acknowledge(this, pkg);
                OrbitUtil.launch(this, pkg);
            });
            wrapper.setOnLongClickListener(v -> {
                openPicker(ACTION_MANAGE, pkg);
                return true;
            });
            visible++;
        }

        if (expanded && visible > 0 && availableHeight > 0) {
            ScrollView scroll = new ScrollView(this);
            scroll.setFillViewport(false);
            scroll.setVerticalScrollBarEnabled(false);
            scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
            scroll.addView(icons);
            panelHeight = Math.min(visible * step, availableHeight);
            panel.addView(scroll, new LinearLayout.LayoutParams(width, panelHeight));
        }

        // "+" solo cuando no hay ninguna app visible. Nunca rota.
        // Si hay iconos, "Añadir" queda dentro de su menu de pulsacion larga.
        if (expanded && visible == 0 && availableHeight >= OrbitUtil.dp(this, 49)) {
            TextView plus = new TextView(this);
            plus.setText("+");
            plus.setTextColor(OrbitUtil.CYAN);
            plus.setTextSize(34);
            plus.setTypeface(null, 1);
            plus.setGravity(Gravity.CENTER);
            plus.setRotation(0f);
            plus.setContentDescription("Añadir aplicación");
            plus.setBackground(OrbitUtil.bubble(this, true));
            plus.setClipToOutline(true);
            // Incluye el simbolo "+" y su contenedor; mantiene el giro fijo.
            plus.setAlpha(0.55f);
            plus.setElevation(OrbitUtil.dp(this, 6));
            LinearLayout.LayoutParams plusParams = new LinearLayout.LayoutParams(
                    OrbitUtil.dp(this, 49), OrbitUtil.dp(this, 49));
            panelHeight = OrbitUtil.dp(this, 49);
            panel.addView(plus, plusParams);
            plus.setOnClickListener(v -> openPicker(ACTION_ADD, null));
        }

        final int panelExtent = panelHeight > 0 ? panelHeight + gap : 0;
        final int anchorOffset = panelAbove ? panelExtent : 0;
        if (panelAbove && panelHeight > 0) {
            LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(width, panelHeight);
            pp.bottomMargin = gap;
            root.addView(panel, pp);
        }
        root.addView(handle, handleParams);
        if (!panelAbove && panelHeight > 0) {
            LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(width, panelHeight);
            pp.topMargin = gap;
            root.addView(panel, pp);
        }

        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                width, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.LEFT | Gravity.TOP;
        params.x = anchorLeft;
        params.y = anchorTop - anchorOffset;
        final int touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
        final float[] rawX = {0f}, rawY = {0f};
        final int[] startX = {0}, startY = {0};
        final boolean[] moving = {false}, reopen = {false};
        handle.setOnTouchListener((v, event) -> {
            if (dock != root) return false;
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    rawX[0] = event.getRawX();
                    rawY[0] = event.getRawY();
                    startX[0] = params.x;
                    startY[0] = params.y + (panel.getParent() == root ? anchorOffset : 0);
                    moving[0] = false;
                    reopen[0] = expanded;
                    return false;
                case MotionEvent.ACTION_MOVE:
                    int dx = Math.round(event.getRawX() - rawX[0]);
                    int dy = Math.round(event.getRawY() - rawY[0]);
                    if (!moving[0] && Math.hypot(dx, dy) > touchSlop) {
                        moving[0] = true;
                        v.cancelLongPress();
                        v.setPressed(false);
                        // Plegar durante el gesto sin retirar el botón que lo recibe.
                        if (panel.getParent() == root) root.removeView(panel);
                        badgeViews.clear();
                        motion.stop();
                        try { motion.start(java.util.Collections.singletonList(bird)); }
                        catch (RuntimeException error) { motion.stop(); }
                        expanded = false;
                        handle.setContentDescription("Desplegar aplicaciones");
                    }
                    if (!moving[0]) return false;
                    params.x = DockPosition.clamp(startX[0] + dx, margin, maxX);
                    params.y = DockPosition.clamp(startY[0] + dy, margin, maxAnchorY);
                    try {
                        manager.updateViewLayout(root, params);
                    } catch (RuntimeException error) {
                        Log.w("ColibriDock", "Se perdió la ventana durante el arrastre", error);
                        mainHandler.post(() -> { if (dock == root) renderDock(); });
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (moving[0]) {
                        positionPrefs.edit()
                                .putFloat(DockPosition.X, DockPosition.fraction(params.x, margin, maxX))
                                .putFloat(DockPosition.Y, DockPosition.fraction(params.y, margin, maxAnchorY))
                                .apply();
                        ColibriBackup.changed(DockService.this);
                        v.setPressed(false);
                        expanded = reopen[0];
                        moving[0] = false;
                        renderDock();
                        return true;
                    }
                    return false;
                default:
                    return false;
            }
        });

        manager.addView(root, params);
        dock = root;
        dockPanel = panel;
        dockHandle = handle;
        dockBird = bird;
        dockParams = params;
        dockAnchorOffset = anchorOffset;
        // Detectar pérdida real de la ventana sin confundirla con un retiro propio.
        root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {}
            @Override public void onViewDetachedFromWindow(View v) {
                if (dock != v || stopped) return;
                RuntimeDiagnostics.event(DockService.this, "Ventana retirada externamente");
                geometryDirty = true;
                scheduleHealthCheck(RETRY_INTERVAL_MS);
            }
        });
        // El ave gira incluso plegada. Al dormir se detiene sin retirar la ventana.
        if (!rotateTargets.isEmpty()) {
            try { motion.start(rotateTargets); }
            catch (RuntimeException error) {
                Log.w("ColibriDock", "Sensor no disponible", error);
                motion.stop();
            }
        }
    }

    private void openPicker(String action, String packageName) {
        if (!isDeviceUnlocked()) return;
        Intent intent = new Intent(this, MainActivity.class);
        intent.setAction(action);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if (packageName != null) intent.putExtra("package", packageName);
        try {
            startActivity(intent);
        } catch (Exception ignored) {
            Toast.makeText(this, "No se pudo abrir el selector",
                    Toast.LENGTH_SHORT).show();
        }
    }

    @Override public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // La pantalla cambia entre vertical y horizontal mientras otras apps estan abiertas.
        // Reconstruir geometria del dock y recalibrar el sensor sin perder la lista.
        geometryDirty = true;
        if (!stopped && !sleeping && isDeviceUnlocked() && !touchInProgress) renderDock();
        else if (touchInProgress) {
            wakeMaintenancePending = true;
            scheduleWakeMaintenance();
        }
    }

    private void refreshBadges() {
        for (Map.Entry<String, View> entry : badgeViews.entrySet()) {
            entry.getValue().setVisibility(
                    NotificationBadgeStore.pending(this, entry.getKey())
                            ? View.VISIBLE : View.GONE);
        }
    }

    private void removeDock() {
        badgeViews.clear();
        if (motion != null) motion.stop();
        LinearLayout old = dock;
        touchInProgress = false;
        dock = null;
        dockPanel = null;
        dockHandle = null;
        dockBird = null;
        dockParams = null;
        dockAnchorOffset = 0;
        if (old != null && manager != null) {
            try { manager.removeViewImmediate(old); } catch (Exception ignored) {}
        }
    }

    @Override public void onTaskRemoved(Intent rootIntent) {
        RuntimeDiagnostics.event(this, "Actividad retirada de recientes");
        // Quitar la actividad de recientes no equivale a detener el servicio.
        scheduleHealthCheck(1000L);
        RecoveryReceiver.schedule(this, true);
        super.onTaskRemoved(rootIntent);
    }

    @Override public void onDestroy() {
        RuntimeDiagnostics.event(this, "Servicio destruido; activo solicitado=" + RecoveryReceiver.enabled(this));
        if (instance == this) instance = null;
        if (!stopped && RecoveryReceiver.enabled(this)) RecoveryReceiver.schedule(this, true);
        stopped = true;
        releaseWakeTest("servicio detenido");
        if (stateHandler != null) stateHandler.removeCallbacksAndMessages(null);
        if (stateThread != null) stateThread.quitSafely();
        stateHandler = null;
        mainHandler.removeCallbacksAndMessages(null);
        removeDock();
        if (screenReceiverRegistered) {
            unregisterReceiver(screenStateReceiver);
            screenReceiverRegistered = false;
        }
        if (badgeReceiverRegistered) {
            unregisterReceiver(badgeReceiver);
            badgeReceiverRegistered = false;
        }
        if (displayManager != null) {
            try { displayManager.unregisterDisplayListener(displayListener); }
            catch (RuntimeException ignored) {}
        }
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
