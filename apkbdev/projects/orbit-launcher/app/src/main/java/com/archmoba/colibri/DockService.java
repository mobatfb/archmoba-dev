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
import android.os.Build;
import android.os.IBinder;
import android.os.Handler;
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
    static final String ACTION_REMOVE = "com.archmoba.colibri.REMOVE";
    static final String ACTION_MANAGE = "com.archmoba.colibri.MANAGE";
    static final String ACTION_REFRESH = "com.archmoba.colibri.REFRESH";
    static final String ACTION_HIDE = "com.archmoba.colibri.HIDE";
    static final String ACTION_STOP = "com.archmoba.colibri.STOP";

    private WindowManager manager;
    private LinearLayout dock;
    private boolean stopped;
    private DockMotion motion;
    private boolean screenReceiverRegistered;
    private boolean sleeping;
    private static final String POSITION_PREFS = "orbit_panel_position";
    private static final String OFFSET_KEY = "vertical_offset_dp";
    private boolean expanded;
    private static final long HEALTH_INTERVAL_MS = 15000L;
    private static final long RETRY_INTERVAL_MS = 3000L;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private int wakeChecks;
    private final Runnable healthCheck = new Runnable() {
        @Override public void run() {
            if (stopped || !isScreenInteractive()) return;
            if (!android.provider.Settings.canDrawOverlays(DockService.this)) {
                stopped = true;
                stopSelf();
                return;
            }
            if (isDeviceUnlocked()) {
                boolean wasSleeping = sleeping;
                sleeping = false;
                if (wasSleeping) OrbitNotificationListener.scanOnUnlock(DockService.this);
                if (dock == null || !dock.isAttachedToWindow()) renderDock();
            } else if (!sleeping || dock != null) {
                sleeping = true;
                expanded = false;
                removeDock();
            }
            scheduleHealthCheck(!sleeping && dock == null ? RETRY_INTERVAL_MS : HEALTH_INTERVAL_MS);
        }
    };
    private final Runnable checkUnlock = new Runnable() {
        @Override public void run() {
            if (stopped || !sleeping) return;
            if (isDeviceUnlocked()) {
                wakeChecks = 0;
                sleeping = false;
                OrbitNotificationListener.scanOnUnlock(DockService.this);
                renderDock();
            } else if (++wakeChecks < 20 && isScreenInteractive()) {
                mainHandler.postDelayed(this, 500L);
            }
        }
    };
    private final Map<String, View> badgeViews = new HashMap<>();

    /**
     * Los broadcasts de pantalla NO se declaran en el manifest:
     * se escuchan dinamicamente durante la vida del servicio.
     */
    private final BroadcastReceiver screenStateReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (intent == null) return;
            String action = intent.getAction();
            if (NotificationBadgeStore.ACTION_CHANGED.equals(action)) {
                if (!sleeping) refreshBadges();
                return;
            }
            if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                sleeping = true;
                expanded = false;
                mainHandler.removeCallbacks(checkUnlock);
                mainHandler.removeCallbacks(healthCheck);
                removeDock();
            } else if (Intent.ACTION_SCREEN_ON.equals(action)
                    || Intent.ACTION_USER_PRESENT.equals(action)) {
                if (sleeping) scheduleUnlockCheck();
                else if (dock == null && isDeviceUnlocked()) renderDock();
                scheduleHealthCheck(HEALTH_INTERVAL_MS);
            }
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        manager = (WindowManager) getSystemService(WINDOW_SERVICE);
        motion = new DockMotion(this);

        IntentFilter screenEvents = new IntentFilter();
        screenEvents.addAction(Intent.ACTION_SCREEN_OFF);
        screenEvents.addAction(Intent.ACTION_SCREEN_ON);
        screenEvents.addAction(Intent.ACTION_USER_PRESENT);
        screenEvents.addAction(NotificationBadgeStore.ACTION_CHANGED);
        // Son broadcasts exclusivos del sistema; registro no exportado.
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(screenStateReceiver, screenEvents,
                    Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(screenStateReceiver, screenEvents);
        }
        screenReceiverRegistered = true;

        sleeping = !isDeviceUnlocked();
        startNotification();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_REFRESH : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            stopped = true;
            stopSelf();
            return START_NOT_STICKY;
        }
        if (Build.VERSION.SDK_INT >= 23
                && !android.provider.Settings.canDrawOverlays(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        // Plegar para mostrar los diálogos, sin eliminar el acceso permanente.
        if (ACTION_HIDE.equals(action)) expanded = false;
        sleeping = !isDeviceUnlocked();
        if (!sleeping) renderDock();
        else {
            expanded = false;
            removeDock();
            if (isScreenInteractive()) scheduleUnlockCheck();
        }
        scheduleHealthCheck(!sleeping && dock == null ? RETRY_INTERVAL_MS : HEALTH_INTERVAL_MS);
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
        Notification notification = builder
                .setSmallIcon(android.R.drawable.ic_menu_add)
                .setContentTitle("COLIBRÍ")
                .setContentText("Colibrí flotante activo · toca para abrir los accesos")
                .setContentIntent(openAction)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel,
                        "Cerrar", stopAction)
                .setOngoing(true)
                .build();
        startForeground(2001, notification);
    }

    private boolean isScreenInteractive() {
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        return pm == null || pm.isInteractive();
    }

    private boolean isDeviceUnlocked() {
        KeyguardManager km = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        return isScreenInteractive() && (km == null || !km.isKeyguardLocked());
    }

    private void scheduleUnlockCheck() {
        mainHandler.removeCallbacks(checkUnlock);
        wakeChecks = 0;
        mainHandler.post(checkUnlock);
    }

    private void scheduleHealthCheck(long delay) {
        mainHandler.removeCallbacks(healthCheck);
        if (!stopped && isScreenInteractive()) mainHandler.postDelayed(healthCheck, delay);
    }

    private void renderDock() {
        removeDock();
        if (stopped || sleeping || !isDeviceUnlocked()) return;
        if (!android.provider.Settings.canDrawOverlays(this)) return;
        try {
            buildDock();
        } catch (RuntimeException error) {
            Log.w("ColibriDock", "No se pudo mostrar el dock; se reintentará", error);
            removeDock();
            scheduleHealthCheck(RETRY_INTERVAL_MS);
        }
    }

    private void buildDock() {

        List<String> selected = expanded ? AppStore.selected(this) : java.util.Collections.emptyList();
        LinearLayout root = new LinearLayout(this);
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
        final int margin = OrbitUtil.dp(this, 6);
        final List<View> rotateTargets = new ArrayList<>();
        LinearLayout icons = new LinearLayout(this);
        icons.setOrientation(LinearLayout.VERTICAL);
        icons.setGravity(Gravity.CENTER_HORIZONTAL);
        // El icono original es el ancla: toque para alternar, arrastre para mover.
        ImageView handle = new ImageView(this);
        handle.setImageResource(R.drawable.colibri_icon);
        handle.setScaleType(ImageView.ScaleType.FIT_CENTER);
        // Contorno circular real, no un cuadrado con esquinas redondeadas.
        GradientDrawable colibriCircle = new GradientDrawable();
        colibriCircle.setShape(GradientDrawable.OVAL);
        colibriCircle.setColor(Color.rgb(3, 11, 26));
        handle.setBackground(colibriCircle);
        handle.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
        handle.setClipToOutline(true);
        int colibriInset = OrbitUtil.dp(this, 3);
        handle.setPadding(colibriInset, colibriInset, colibriInset, colibriInset);
        handle.setContentDescription(expanded ? "Plegar aplicaciones" : "Desplegar aplicaciones");
        handle.setElevation(OrbitUtil.dp(this, 5));
        handle.setOnClickListener(v -> {
            expanded = !expanded;
            renderDock();
        });
        handle.setOnLongClickListener(v -> {
            openPicker(ACTION_ADD, null);
            return true;
        });
        LinearLayout.LayoutParams handleParams = new LinearLayout.LayoutParams(bubbleSize, bubbleSize);

        // Ancla estable al plegar/desplegar, adaptada a la orientación.
        DisplayMetrics bounds = new DisplayMetrics();
        manager.getDefaultDisplay().getMetrics(bounds);
        final int screenHeight = bounds.heightPixels;
        final int baseAnchor = (screenHeight - bubbleSize) / 2 - step;
        final android.content.SharedPreferences positionPrefs =
                getSharedPreferences(POSITION_PREFS, MODE_PRIVATE);
        final int savedPx = OrbitUtil.dp(this, positionPrefs.getInt(OFFSET_KEY, 0));
        final int anchorTop = Math.max(margin, Math.min(
                Math.max(margin, screenHeight - bubbleSize - margin), baseAnchor + savedPx));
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
            if (getPackageManager().getLaunchIntentForPackage(pkg) == null) continue;
            ImageView icon = new ImageView(this);
            try {
                icon.setImageDrawable(getPackageManager()
                        .getApplicationIcon(pkg));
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
            dot.setVisibility(NotificationBadgeStore.pending(this, pkg)
                    ? View.VISIBLE : View.GONE);
            badgeViews.put(pkg, dot);
            FrameLayout.LayoutParams dotParams = new FrameLayout.LayoutParams(
                    OrbitUtil.dp(this, 13), OrbitUtil.dp(this, 13),
                    Gravity.RIGHT | Gravity.TOP);
            wrapper.addView(dot, dotParams);
            icons.addView(wrapper, item);
            rotateTargets.add(icon);
            wrapper.setOnClickListener(v -> {
                NotificationBadgeStore.acknowledge(this, pkg);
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
        final int rootHeight = bubbleSize + panelExtent;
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
        params.gravity = Gravity.RIGHT | Gravity.TOP;
        params.x = 0;
        params.y = anchorTop - anchorOffset;
        final int maxY = Math.max(margin, screenHeight - rootHeight - margin);
        final int touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
        final float[] startRawY = {0f};
        final int[] startY = {params.y};
        final boolean[] moving = {false};
        handle.setOnTouchListener((v, event) -> {
            if (dock != root) return false;
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    startRawY[0] = event.getRawY();
                    startY[0] = params.y;
                    moving[0] = false;
                    // Dejar que ImageView gestione toque y pulsación larga.
                    return false;
                case MotionEvent.ACTION_MOVE:
                    int difference = Math.round(event.getRawY() - startRawY[0]);
                    if (!moving[0] && Math.abs(difference) > touchSlop) {
                        moving[0] = true;
                        v.cancelLongPress();
                        v.setPressed(false);
                    }
                    if (!moving[0]) return false;
                    int requested = Math.max(margin, Math.min(maxY, startY[0] + difference));
                    if (requested != params.y) {
                        params.y = requested;
                        try {
                            manager.updateViewLayout(root, params);
                        } catch (RuntimeException error) {
                            Log.w("ColibriDock", "Se perdió la ventana durante el arrastre", error);
                            mainHandler.post(() -> { if (dock == root) renderDock(); });
                        }
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (moving[0]) {
                        int offsetDp = Math.round((params.y + anchorOffset - baseAnchor)
                                / getResources().getDisplayMetrics().density);
                        positionPrefs.edit().putInt(OFFSET_KEY, offsetDp).apply();
                        v.setPressed(false);
                        return true;
                    }
                    return false;
                default:
                    return false;
            }
        });

        manager.addView(root, params);
        dock = root;
        // Sensores apagados en el estado plegado; el colibrí no gira.
        if (expanded && !rotateTargets.isEmpty()) {
            try { motion.start(rotateTargets); }
            catch (RuntimeException error) {
                Log.w("ColibriDock", "Sensor no disponible", error);
                motion.stop();
            }
        }
    }

    private void openPicker(String action, String packageName) {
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
        if (!stopped && !sleeping) renderDock();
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
        if (dock != null && manager != null) {
            try { manager.removeViewImmediate(dock); } catch (Exception ignored) {}
            dock = null;
        }
    }

    @Override public void onTaskRemoved(Intent rootIntent) {
        // Quitar la actividad de recientes no equivale a detener el servicio.
        scheduleHealthCheck(1000L);
        super.onTaskRemoved(rootIntent);
    }

    @Override public void onDestroy() {
        stopped = true;
        mainHandler.removeCallbacksAndMessages(null);
        removeDock();
        if (screenReceiverRegistered) {
            unregisterReceiver(screenStateReceiver);
            screenReceiverRegistered = false;
        }
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
