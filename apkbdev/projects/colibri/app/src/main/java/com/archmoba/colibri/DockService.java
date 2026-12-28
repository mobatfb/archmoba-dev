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
    private boolean geometryDirty;
    private boolean stopped;
    private boolean inForeground;
    private DockMotion motion;
    private boolean screenReceiverRegistered;
    private boolean badgeReceiverRegistered;
    private DisplayManager displayManager;
    private PowerManager powerManager;
    private KeyguardManager keyguardManager;
    private final UnlockGate gate = new UnlockGate();
    private boolean touchInProgress;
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
                + "; espera de desbloqueo " + running.gate.locked()
                + "; temporizador de 2 s " + running.gate.waiting()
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

    private void suspendDock() {
        stateEpoch++;
        gate.lock();
        mainHandler.removeCallbacks(revealDock);
        mainHandler.removeCallbacks(scanBadges);
        if (screenOffElapsed < 0L) {
            screenOffElapsed = SystemClock.elapsedRealtime();
            screenOffUptime = SystemClock.uptimeMillis();
        }
        if (diagnosticWakeLock != null) testSawScreenOff = true;
        expanded = false;
        // Retirar solo la ventana. El servicio y los receptores continúan activos.
        removeDock();
        scheduleHealthCheck(LOCKED_HEALTH_INTERVAL_MS);
    }

    private void restoreKnownUnlocked(boolean manualStart) {
        if (stopped) return;
        long now = SystemClock.uptimeMillis();
        if (gate.unlocked(now, manualStart)) {
            stateEpoch++;
            lastWakeUptime = now;
            firstTouchUptime = -1L;
            mainHandler.postAtTime(revealDock, gate.deadline());
            if (screenOffElapsed >= 0L) {
                long total = SystemClock.elapsedRealtime() - screenOffElapsed;
                long active = now - screenOffUptime;
                RuntimeDiagnostics.event(this, "Bloqueo " + total + " ms, suspensión CPU aprox "
                        + Math.max(0L, total - active) + " ms");
                screenOffElapsed = -1L;
            }
            if (testSawScreenOff) releaseWakeTest("desbloqueo");
            RuntimeDiagnostics.event(this, "Desbloqueo confirmado, mostrar en 2 s");
        }
        if (manualStart && touchInProgress) geometryDirty = true;
        if (!gate.ready() || touchInProgress) return;
        if (manualStart || geometryDirty || dock == null || !dock.isAttachedToWindow()) {
            renderDock();
        }
    }

    private final Runnable revealDock = new Runnable() {
        @Override public void run() {
            if (stopped || !gate.waiting()) return;
            boolean open = isDeviceUnlocked();
            if (!gate.finish(SystemClock.uptimeMillis(), open)) {
                if (gate.locked()) suspendDock();
                else mainHandler.postAtTime(this, gate.deadline());
                return;
            }
            stateEpoch++;
            renderDock();
            if (dock != null) {
                RuntimeDiagnostics.event(DockService.this, "Flotante restaurado en "
                        + (SystemClock.uptimeMillis() - lastWakeUptime) + " ms desde desbloqueo");
                mainHandler.postDelayed(scanBadges, 600L);
            }
            scheduleHealthCheck(nextCheckDelay());
        }
    };

    private final Runnable scanBadges = () -> {
        if (stopped || !gate.ready() || !isDeviceUnlocked()) return;
        try { OrbitNotificationListener.scanOnUnlock(DockService.this); }
        catch (RuntimeException error) {
            Log.w("ColibriDock", "No se pudieron actualizar avisos", error);
        }
    };

    private void signalWake(String source) {
        if (stopped) return;
        if (gate.locked()) RuntimeDiagnostics.event(this, source + " recibido");
        // No confiar en encendido, brillo o desbloqueo por sí solos.
        requestStateProbe();
    }

    private final DisplayManager.DisplayListener displayListener = new DisplayManager.DisplayListener() {
        @Override public void onDisplayAdded(int id) {}
        @Override public void onDisplayRemoved(int id) {}
        @Override public void onDisplayChanged(int id) {
            if (stopped || id != Display.DEFAULT_DISPLAY || displayManager == null) return;
            Display screen = displayManager.getDisplay(id);
            if (screen == null) return;
            if (screen.getState() == Display.STATE_ON && isScreenInteractive()) {
                if (gate.locked()) signalWake("DISPLAY_ON");
            } else if (!isScreenInteractive() && !gate.locked()) {
                suspendDock();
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
                unlocked = screen && keyguardOpen();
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
                        restoreKnownUnlocked(false);
                    } else if (!gate.locked()) {
                        suspendDock();
                    }
                    if (!visibleScreen && diagnosticWakeLock != null) testSawScreenOff = true;
                }
                if (repeat || epoch != stateEpoch) {
                    scheduleHealthCheck(100L);
                } else {
                    scheduleHealthCheck(gate.locked() && visibleScreen ? 250L : nextCheckDelay());
                }
            });
        });
        if (!sent) probeInFlight = false;
    }

    private final Runnable healthCheck = this::requestStateProbe;
    private final Map<String, View> badgeViews = new HashMap<>();

    /**
     * Los broadcasts de pantalla NO se declaran en el manifest:
     * se escuchan dinamicamente durante la vida del servicio.
     */
    private final BroadcastReceiver screenStateReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (intent == null || stopped) return;
            String action = intent.getAction();
            if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                suspendDock();
                RuntimeDiagnostics.event(DockService.this, "Pantalla apagada, flotante retirado");
                RecoveryReceiver.schedule(DockService.this, true);
            } else if (Intent.ACTION_USER_PRESENT.equals(action)) {
                // Invalidar la muestra tomada durante el bloqueo. El plazo empieza
                // aquí aunque el hilo de mantenimiento siga ocupado.
                stateEpoch++;
                if (isDeviceUnlocked()) restoreKnownUnlocked(false);
                else signalWake("USER_PRESENT");
            } else if (Intent.ACTION_SCREEN_ON.equals(action)) {
                signalWake("SCREEN_ON");
            }
        }
    };

    private final BroadcastReceiver badgeReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (intent != null && NotificationBadgeStore.ACTION_CHANGED.equals(intent.getAction())
                    && gate.ready() && !stopped) refreshBadges();
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        // Cumplir el plazo de primer plano antes de iniciar sensores y sondeos.
        try {
            startNotification();
            inForeground = true;
        } catch (RuntimeException denied) {
            RuntimeDiagnostics.event(this, "Primer plano no disponible: "
                    + denied.getClass().getSimpleName());
            return;
        }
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
        if (!inForeground) {
            // Android puede denegar la promoción aun si aceptó el inicio.
            // onDestroy mantiene el respaldo únicamente si sigue autorizado.
            stopSelf();
            return START_NOT_STICKY;
        }
        stopped = false;
        if (ACTION_HIDE.equals(action)) expanded = false;
        if (isDeviceUnlocked()) {
            restoreKnownUnlocked(!automatic);
        } else {
            suspendDock();
        }
        RecoveryReceiver.schedule(this, gate.locked());
        scheduleHealthCheck(nextCheckDelay());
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
                .setContentText("El botón flotante vuelve 2 s después de desbloquear")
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

    private boolean keyguardOpen() {
        return keyguardManager != null && !keyguardManager.isKeyguardLocked()
                && !keyguardManager.isDeviceLocked();
    }

    private boolean isDeviceUnlocked() {
        return isScreenInteractive() && keyguardOpen();
    }

    private long nextCheckDelay() {
        if (gate.locked()) return LOCKED_HEALTH_INTERVAL_MS;
        if (gate.waiting()) return 250L;
        return dock == null || geometryDirty ? RETRY_INTERVAL_MS : HEALTH_INTERVAL_MS;
    }

    private void scheduleHealthCheck(long delay) {
        mainHandler.removeCallbacks(healthCheck);
        if (!stopped) mainHandler.postDelayed(healthCheck, delay);
    }

    private void renderDock() {
        if (stopped || !inForeground || !gate.ready()
                || !android.provider.Settings.canDrawOverlays(this)) return;
        if (!isDeviceUnlocked()) {
            suspendDock();
            return;
        }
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
                    acceptedGesture = dock == this && gate.ready() && isDeviceUnlocked();
                    final long lockQuery = SystemClock.uptimeMillis()-entered;
                    if (!acceptedGesture || inputDelay >= 250L || lockQuery >= 100L) {
                        RuntimeDiagnostics.event(DockService.this, "Entrada táctil: entrega " + inputDelay
                                + " ms; comprobación bloqueo " + lockQuery + " ms; autorizado=" + acceptedGesture);
                    }
                    if (!acceptedGesture) {
                        RuntimeDiagnostics.event(DockService.this, "Toque recibido con bloqueo activo; descartado");
                        return true;
                    }
                    touchInProgress = true;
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
                        if (geometryDirty && dock == this) scheduleHealthCheck(0L);
                    }
                }
            }

            @Override protected void onWindowVisibilityChanged(int visibility) {
                super.onWindowVisibilityChanged(visibility);
                if (dock == this) {
                    RuntimeDiagnostics.event(DockService.this,
                            "Visibilidad de ventana: " + (visibility == View.VISIBLE ? "VISIBLE" : "OCULTA " + visibility));
                    // Algunas capas de Android ocultan la ventana antes de SCREEN_OFF.
                    if (visibility != View.VISIBLE) scheduleHealthCheck(100L);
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
        // Detectar pérdida real de la ventana sin confundirla con un retiro propio.
        root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {}
            @Override public void onViewDetachedFromWindow(View v) {
                if (dock != v || stopped) return;
                RuntimeDiagnostics.event(DockService.this, "Ventana retirada externamente");
                geometryDirty = true;
                touchInProgress = false;
                scheduleHealthCheck(250L);
            }
        });
        // El ave gira incluso plegada mientras la pantalla está desbloqueada.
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
        if (!touchInProgress && gate.ready()) renderDock();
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
        if (old != null && manager != null) {
            old.cancelPendingInputEvents();
            try { manager.removeViewImmediate(old); } catch (Exception ignored) {}
        }
    }

    @Override public void onTaskRemoved(Intent rootIntent) {
        if (!stopped && inForeground) {
            RuntimeDiagnostics.event(this, "Actividad retirada de recientes");
            // El servicio es independiente de la tarea. Revisar la ventana
            // ahora y dejar una comprobación externa por si se pierde el proceso.
            requestStateProbe();
            RecoveryReceiver.schedule(this, true);
        }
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
