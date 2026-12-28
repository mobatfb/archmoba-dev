package com.archmoba.colibri;

import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Dos listas nativas, búsqueda inmediata y reordenación por arrastre. */
final class SettingsPanel extends LinearLayout {
    static final int BG = Color.rgb(10, 18, 30);
    private static final int SURFACE = Color.rgb(20, 32, 47);
    private static final int STROKE = Color.rgb(43, 65, 84);
    private static final int TEXT = Color.rgb(240, 247, 255);
    private static final int MUTED = Color.rgb(156, 177, 197);
    private final MainActivity host;
    private final PackageManager pm;
    private final EditText search;
    private final TextView selectedTitle, availableTitle, save, restore, notifications, addLink, folder;
    private final ListView selectedList, availableList;
    private final Rows selectedAdapter, availableAdapter;
    private final List<Entry> installed = new ArrayList<>();
    private final Map<String, Entry> entries = new HashMap<>();
    private final List<Entry> selected = new ArrayList<>(), available = new ArrayList<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean dragActive;
    private String dragPackage;
    private int dropIndex = -1;
    private float lastDragY;
    private int scrollDirection;
    private boolean backupBusy;

    private static final class Entry {
        final String pkg, label;
        final boolean installed;
        Entry(String pkg, String label, boolean installed) {
            this.pkg = pkg; this.label = label; this.installed = installed;
        }
    }

    private static final class DragToken {
        final String pkg;
        DragToken(String pkg) { this.pkg = pkg; }
    }

    SettingsPanel(MainActivity activity) {
        super(activity);
        host = activity;
        pm = activity.getPackageManager();
        setOrientation(VERTICAL);
        setBackgroundColor(BG);
        setPadding(dp(16), dp(12), dp(16), dp(10));
        setFocusableInTouchMode(true);

        LinearLayout header = horizontal();
        LinearLayout branding = new LinearLayout(host);
        branding.setOrientation(VERTICAL);
        TextView title = text("COLIBRÍ", 24, TEXT, true);
        branding.addView(title);
        branding.addView(text("Administra tus accesos flotantes", 12, MUTED, false));
        header.addView(branding, new LayoutParams(0, -2, 1));
        TextView done = button("Listo", true);
        done.setContentDescription("Cerrar configuración");
        done.setOnClickListener(v -> { hideKeyboard(); host.closePanel(); });
        TextView battery = button("Batería", false);
        battery.setContentDescription("Ajustes de permanencia y batería");
        battery.setOnClickListener(v -> { hideKeyboard(); host.showPersistenceSettings(); });
        LayoutParams batteryParams = new LayoutParams(dp(72), dp(44));
        batteryParams.rightMargin = dp(6);
        header.addView(battery, batteryParams);
        header.addView(done, new LayoutParams(dp(72), dp(44)));
        addView(header, new LayoutParams(-1, -2));

        search = new EditText(host);
        search.setSingleLine(true);
        search.setTextSize(15);
        search.setTextColor(TEXT);
        search.setHintTextColor(MUTED);
        search.setHint("Buscar aplicación instalada…");
        search.setBackground(shape(SURFACE, STROKE, 12));
        search.setPadding(dp(14), 0, dp(14), 0);
        search.setSelectAllOnFocus(false);
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        LinearLayout searchRow = horizontal();
        searchRow.addView(search, new LayoutParams(0, dp(48), 1));
        addLink = button("+ Enlace", true);
        addLink.setContentDescription("Añadir acceso directo a un enlace");
        addLink.setOnClickListener(v -> showLinkEditor(null, "", ""));
        LayoutParams linkParams = new LayoutParams(dp(98), dp(48));
        linkParams.leftMargin = dp(8);
        searchRow.addView(addLink, linkParams);
        LayoutParams searchParams = new LayoutParams(-1, -2);
        searchParams.topMargin = dp(14);
        addView(searchRow, searchParams);

        selectedTitle = text("", 15, TEXT, true);
        addSection(selectedTitle);
        TextView tip = text("Arrastra ≡ para ordenar · ✎ para editar · − para quitar", 12, MUTED, false);
        addView(tip, new LayoutParams(-1, -2));
        selectedList = list();
        selectedAdapter = new Rows(true);
        selectedList.setAdapter(selectedAdapter);
        selectedList.setOnDragListener(this::onSelectedDrag);
        addView(selectedList, new LayoutParams(-1, 0, 1));

        availableTitle = text("", 15, TEXT, true);
        addSection(availableTitle);
        availableList = list();
        availableAdapter = new Rows(false);
        availableList.setAdapter(availableAdapter);
        availableList.setOnItemClickListener((p, v, position, id) -> {
            if (position >= 0 && position < available.size()) addApp(available.get(position).pkg);
        });
        addView(availableList, new LayoutParams(-1, 0, 1));

        LinearLayout footer = horizontal();
        save = button("Respaldar", false);
        restore = button("Restaurar", false);
        notifications = button("Avisos", false);
        folder = button("Carpeta", false);
        folder.setContentDescription("Carpeta permanente de COLIBRÍ");
        folder.setOnClickListener(v -> { hideKeyboard(); host.showFolderSettings(); });
        save.setOnClickListener(v -> {
            hideKeyboard();
            boolean containsLinks = false;
            for (String id : AppStore.selected(host)) if (CustomLink.isLink(id)) { containsLinks = true; break; }
            if (containsLinks) new android.app.AlertDialog.Builder(host)
                    .setTitle("Respaldar accesos")
                    .setMessage("El archivo incluirá las direcciones de tus enlaces. Guárdalo en un lugar de confianza y no lo compartas si contiene proyectos privados.")
                    .setPositiveButton("Continuar", (d, which) -> host.chooseBackup(false))
                    .setNegativeButton("Cancelar", null).show();
            else host.chooseBackup(false);
        });
        restore.setOnClickListener(v -> {
            hideKeyboard();
            new android.app.AlertDialog.Builder(host)
                    .setTitle("Restaurar configuración")
                    .setMessage("El respaldo reemplazará los accesos y la posición guardados, incluidos los enlaces personalizados.")
                    .setPositiveButton("Continuar", (d, which) -> host.chooseBackup(true))
                    .setNegativeButton("Cancelar", null).show();
        });
        notifications.setOnClickListener(v -> { hideKeyboard(); host.showNotificationSettings(); });
        for (TextView action : new TextView[]{folder, save, restore, notifications}) {
            LayoutParams p = new LayoutParams(0, dp(44), 1);
            p.setMargins(dp(3), 0, dp(3), 0);
            footer.addView(action, p);
        }
        LayoutParams footerParams = new LayoutParams(-1, -2);
        footerParams.topMargin = dp(8);
        addView(footer, footerParams);

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                filterAvailable();
                availableList.setSelection(0);
            }
            @Override public void afterTextChanged(Editable e) {}
        });
        search.setOnEditorActionListener((v, action, event) -> {
            hideKeyboard();
            return true;
        });
        requestFocus();
        reloadInstalled();
        refreshNotifications();
        refreshFolder();
    }

    void refreshFolder() {
        folder.setText(ColibriBackup.folderLinked(host) ? "Carpeta ✓" : "Carpeta");
    }

    String query() { return search.getText().toString(); }
    void setQuery(String value) { search.setText(value == null ? "" : value); }

    void reloadInstalled() {
        installed.clear();
        entries.clear();
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        Set<String> seen = new HashSet<>();
        seen.add(host.getPackageName());
        for (ResolveInfo info : pm.queryIntentActivities(launcher, 0)) {
            if (info.activityInfo == null) continue;
            String pkg = info.activityInfo.packageName;
            if (!seen.add(pkg)) continue;
            String label;
            try { label = String.valueOf(info.loadLabel(pm)); }
            catch (Exception ignored) { label = pkg; }
            Entry entry = new Entry(pkg, label, true);
            installed.add(entry);
            entries.put(pkg, entry);
        }
        Collections.sort(installed, (x, y) -> x.label.compareToIgnoreCase(y.label));
        refresh();
    }

    void refresh() {
        selected.clear();
        for (String pkg : AppStore.selected(host)) {
            Entry entry = entries.get(pkg);
            CustomLink link = CustomLink.read(pkg);
            // Los accesos restaurados de aplicaciones ausentes se conservan.
            selected.add(link != null ? new Entry(pkg, link.label, true)
                    : entry != null ? entry : new Entry(pkg, AppStore.label(host, pkg), false));
        }
        selectedTitle.setText("Mis accesos  ·  " + selected.size());
        selectedAdapter.notifyDataSetChanged();
        filterAvailable();
        refreshFolder();
    }

    private void filterAvailable() {
        String q = query().trim().toLowerCase(Locale.ROOT);
        Set<String> used = new HashSet<>();
        for (Entry e : selected) used.add(e.pkg);
        available.clear();
        for (Entry e : installed) {
            if (!used.contains(e.pkg) && (e.label.toLowerCase(Locale.ROOT).contains(q)
                    || e.pkg.toLowerCase(Locale.ROOT).contains(q))) available.add(e);
        }
        availableTitle.setText("Disponibles  ·  " + available.size());
        availableAdapter.notifyDataSetChanged();
    }

    void reveal(String pkg) {
        if (pkg == null) return;
        int i = indexOf(pkg);
        if (i >= 0) selectedList.setSelection(i);
    }

    void setBackupBusy(boolean value) {
        backupBusy = value;
        save.setEnabled(!value);
        restore.setEnabled(!value);
        addLink.setEnabled(!value);
        folder.setEnabled(!value);
        selectedList.setEnabled(!value);
        availableList.setEnabled(!value);
        save.setText(value ? "Procesando…" : "Respaldar");
    }

    void refreshNotifications() {
        notifications.setText(host.hasListenerAccess() ? "Avisos ✓" : "Avisos");
    }

    void showLinkEditor(String previous, String suggestedUrl, String suggestedName) {
        if (backupBusy || dragActive) return;
        hideKeyboard();
        CustomLink old = CustomLink.read(previous);
        String urlValue = old != null ? old.url : suggestedUrl == null ? "" : suggestedUrl;
        String nameValue = old != null ? old.label : suggestedName == null ? "" : suggestedName.trim();
        if (nameValue.length() > 80) nameValue = nameValue.substring(0, 80);
        if (nameValue.isEmpty() && !urlValue.isEmpty()) nameValue = CustomLink.defaultLabel(urlValue);
        LinearLayout form = new LinearLayout(host);
        form.setOrientation(VERTICAL);
        form.setPadding(dp(20), dp(12), dp(20), dp(8));
        EditText name = new EditText(host);
        name.setSingleLine(true);
        name.setHint("Nombre (ej. BRYAN PAREDES)");
        name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(80)});
        name.setText(nameValue);
        form.addView(name, new LayoutParams(-1, -2));
        EditText url = new EditText(host);
        url.setSingleLine(true);
        url.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        url.setHint("https://…");
        url.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(2048)});
        url.setText(urlValue);
        form.addView(url, new LayoutParams(-1, -2));
        TextView paste = text("Pegar enlace", 14, OrbitUtil.CYAN, true);
        paste.setPadding(dp(8), dp(10), dp(8), dp(10));
        form.addView(paste, new LayoutParams(-1, -2));
        android.widget.Spinner icon = new android.widget.Spinner(host);
        android.widget.ArrayAdapter<String> kinds = new android.widget.ArrayAdapter<>(host,
                android.R.layout.simple_spinner_item, new String[]{"Página web (globo)", "Proyecto (carpeta)", "Conversación (chat)"});
        kinds.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        icon.setAdapter(kinds);
        icon.setSelection(old != null ? old.icon : CustomLink.suggestedIcon(urlValue));
        form.addView(icon, new LayoutParams(-1, dp(48)));
        paste.setOnClickListener(v -> {
            android.content.ClipboardManager cb = (android.content.ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
            ClipData clip = cb == null ? null : cb.getPrimaryClip();
            String value = clip == null || clip.getItemCount() == 0 ? "" : CustomLink.sharedUrl(clip.getItemAt(0).getText());
            if (value.isEmpty()) {
                android.widget.Toast.makeText(host, "No hay un enlace web en el portapapeles", android.widget.Toast.LENGTH_SHORT).show();
                return;
            }
            url.setText(value);
            if (name.getText().toString().trim().isEmpty()) name.setText(CustomLink.defaultLabel(value));
            icon.setSelection(CustomLink.suggestedIcon(value));
        });
        android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(host)
                .setTitle(old == null ? "Añadir acceso directo" : "Editar acceso directo")
                .setMessage("Usa la dirección del proyecto, conversación o página. Android elegirá la app compatible o el navegador. Una vez guardado, toca ✎ para elegir una imagen personalizada.")
                .setView(form)
                .setPositiveButton("Guardar", null)
                .setNegativeButton("Cancelar", null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String address = CustomLink.validateUrl(url.getText().toString());
                    if (address == null) { url.setError("Escribe un enlace http:// o https:// válido"); return; }
                    String label = name.getText().toString().trim();
                    if (label.isEmpty()) { name.setError("Escribe un nombre"); return; }
                    String next = CustomLink.encode(label, address, icon.getSelectedItemPosition());
                    if (next == null) { url.setError("Nombre o enlace no válido o demasiado largo"); return; }
                    if (!AppStore.saveLink(host, previous, next)) {
                        android.widget.Toast.makeText(host, "Acceso duplicado o límite de 100 enlaces alcanzado", android.widget.Toast.LENGTH_LONG).show();
                        return;
                    }
                    dialog.dismiss();
                    refresh();
                    reveal(next);
                }));
        dialog.show();
    }

    private void showEntryEditor(Entry entry) {
        if (backupBusy || dragActive) return;
        CustomLink link = CustomLink.read(entry.pkg);
        java.util.List<String> choices = new ArrayList<>();
        if (link != null) choices.add("Editar nombre y enlace");
        choices.add("Elegir imagen de la galería");
        if (IconStore.has(host, entry.pkg)) choices.add("Restaurar icono original");
        new android.app.AlertDialog.Builder(host)
                .setTitle(entry.label)
                .setItems(choices.toArray(new String[0]), (d, index) -> {
                    String option = choices.get(index);
                    if (option.startsWith("Editar")) showLinkEditor(entry.pkg, "", "");
                    else if (option.startsWith("Elegir")) host.chooseIcon(entry.pkg);
                    else {
                        IconStore.reset(host, entry.pkg);
                        refresh();
                    }
                }).setNegativeButton("Cerrar", null).show();
    }

    private void addApp(String pkg) {
        if (backupBusy || dragActive) return;
        if (AppStore.add(host, pkg)) {
            refresh();
            reveal(pkg);
        }
    }

    private void removeApp(String pkg) {
        if (backupBusy || dragActive) return;
        AppStore.remove(host, pkg);
        refresh();
    }

    private int indexOf(String pkg) {
        for (int i = 0; i < selected.size(); i++) {
            if (selected.get(i).pkg.equals(pkg)) return i;
        }
        return -1;
    }

    private void moveTo(String pkg, int index) {
        if (backupBusy) return;
        if (AppStore.moveTo(host, pkg, index)) refresh();
    }

    private boolean startDrag(View handle, View row, String pkg) {
        if (backupBusy || dragActive || selected.size() < 2) return false;
        hideKeyboard();
        return row.startDragAndDrop(ClipData.newPlainText("COLIBRI", ""),
                new View.DragShadowBuilder(row), new DragToken(pkg), 0);
    }

    private void attachDragHandle(TextView grip, View row, Entry entry) {
        final float[] x = {0}, y = {0};
        final boolean[] started = {false};
        final int slop = ViewConfiguration.get(host).getScaledTouchSlop();
        grip.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    x[0] = event.getRawX();
                    y[0] = event.getRawY();
                    started[0] = false;
                    v.getParent().requestDisallowInterceptTouchEvent(true);
                    return false;
                case MotionEvent.ACTION_MOVE:
                    if (!started[0] && Math.hypot(event.getRawX()-x[0], event.getRawY()-y[0]) > slop) {
                        v.cancelLongPress();
                        v.setPressed(false);
                        started[0] = startDrag(v, row, entry.pkg);
                        return true;
                    }
                    return started[0];
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.getParent().requestDisallowInterceptTouchEvent(false);
                    return started[0];
                default:
                    return started[0];
            }
        });
        grip.setOnLongClickListener(v -> startDrag(v, row, entry.pkg));
        // Alternativa accesible para quienes no pueden hacer el gesto.
        grip.setOnClickListener(v -> {
            if (backupBusy || dragActive) return;
            int from = indexOf(entry.pkg);
            if (from < 0) return;
            PopupMenu menu = new PopupMenu(host, grip);
            menu.getMenu().add(0, 1, 0, "Subir").setEnabled(from > 0);
            menu.getMenu().add(0, 2, 1, "Bajar").setEnabled(from < selected.size()-1);
            menu.setOnMenuItemClickListener(item -> {
                int current = indexOf(entry.pkg);
                if (current >= 0) moveTo(entry.pkg, current + (item.getItemId() == 1 ? -1 : 1));
                return true;
            });
            menu.show();
        });
    }

    private boolean onSelectedDrag(View view, DragEvent e) {
        if (!(e.getLocalState() instanceof DragToken)) return false;
        DragToken token = (DragToken) e.getLocalState();
        switch (e.getAction()) {
            case DragEvent.ACTION_DRAG_STARTED:
                if (backupBusy || indexOf(token.pkg) < 0) return false;
                dragActive = true;
                dragPackage = token.pkg;
                setDropIndex(indexOf(token.pkg));
                return true;
            case DragEvent.ACTION_DRAG_ENTERED:
                return true;
            case DragEvent.ACTION_DRAG_LOCATION:
                lastDragY = e.getY();
                updateTarget();
                int edge = Math.min(dp(48), selectedList.getHeight()/3);
                setScrollDirection(lastDragY < edge ? -1
                        : lastDragY > selectedList.getHeight()-edge ? 1 : 0);
                return true;
            case DragEvent.ACTION_DRAG_EXITED:
                setScrollDirection(0);
                setDropIndex(-1);
                return true;
            case DragEvent.ACTION_DROP:
                lastDragY = e.getY();
                updateTarget();
                int destination = dropIndex;
                clearDrag();
                if (destination >= 0) {
                    moveTo(token.pkg, destination);
                    reveal(token.pkg);
                    return true;
                }
                return false;
            case DragEvent.ACTION_DRAG_ENDED:
                clearDrag();
                return true;
            default:
                return true;
        }
    }

    private void updateTarget() {
        if (selected.isEmpty()) { setDropIndex(-1); return; }
        int position = selectedList.pointToPosition(dp(20), Math.round(lastDragY));
        if (position == android.widget.AdapterView.INVALID_POSITION) {
            int first = selectedList.getFirstVisiblePosition();
            int last = selectedList.getLastVisiblePosition();
            View top = selectedList.getChildAt(0);
            position = top != null && lastDragY < top.getTop() ? first : last;
        }
        setDropIndex(Math.max(0, Math.min(selected.size()-1, position)));
    }

    private final Runnable autoScroll = new Runnable() {
        @Override public void run() {
            if (!dragActive || scrollDirection == 0) return;
            selectedList.scrollListBy(scrollDirection * dp(12));
            updateTarget();
            handler.postDelayed(this, 40);
        }
    };

    private void setScrollDirection(int direction) {
        if (scrollDirection == direction) return;
        scrollDirection = direction;
        handler.removeCallbacks(autoScroll);
        if (direction != 0) handler.post(autoScroll);
    }

    private void setDropIndex(int value) {
        dropIndex = value;
        int first = selectedList.getFirstVisiblePosition();
        for (int i = 0; i < selectedList.getChildCount(); i++) {
            View child = selectedList.getChildAt(i);
            child.setBackground(rowShape(first + i == dropIndex, true));
            if (child.getTag() instanceof String)
                child.setAlpha(dragActive && child.getTag().equals(dragPackage) ? .45f : 1f);
        }
    }

    private void clearDrag() {
        dragActive = false;
        dragPackage = null;
        setScrollDirection(0);
        setDropIndex(-1);
    }

    @Override protected void onDetachedFromWindow() {
        handler.removeCallbacksAndMessages(null);
        super.onDetachedFromWindow();
    }

    private final class Rows extends BaseAdapter {
        private final boolean chosen;
        Rows(boolean chosen) { this.chosen = chosen; }
        private List<Entry> values() { return chosen ? selected : available; }
        @Override public int getCount() { return Math.max(1, values().size()); }
        @Override public Object getItem(int i) { return values().isEmpty() ? null : values().get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public boolean isEnabled(int i) { return !values().isEmpty(); }

        @Override public View getView(int position, View convertView, ViewGroup parent) {
            Entry entry = (Entry) getItem(position);
            if (entry == null) {
                TextView empty = text(chosen ? "Añade una app de abajo o pulsa + Enlace."
                        : "No hay aplicaciones disponibles para esta búsqueda.", 13, MUTED, false);
                empty.setGravity(Gravity.CENTER);
                empty.setPadding(dp(12), dp(14), dp(12), dp(14));
                empty.setLayoutParams(new android.widget.AbsListView.LayoutParams(-1, dp(64)));
                return empty;
            }
            LinearLayout row = horizontal();
            row.setTag(entry.pkg);
            row.setPadding(dp(8), dp(5), dp(6), dp(5));
            row.setLayoutParams(new android.widget.AbsListView.LayoutParams(-1, dp(58)));
            row.setBackground(rowShape(chosen && position == dropIndex, chosen));
            row.setAlpha(chosen && dragActive && entry.pkg.equals(dragPackage) ? .45f : 1f);

            if (chosen) {
                TextView grip = text("≡", 27, OrbitUtil.CYAN, true);
                grip.setGravity(Gravity.CENTER);
                grip.setContentDescription("Ordenar " + entry.label + ". Arrastra o toca para mover.");
                grip.setClickable(true);
                grip.setFocusable(true);
                row.addView(grip, new LayoutParams(dp(42), -1));
                attachDragHandle(grip, row, entry);
            }

            ImageView icon = new ImageView(host);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            CustomLink link = CustomLink.read(entry.pkg);
            try {
                Drawable custom = IconStore.drawable(host, entry.pkg);
                icon.setImageDrawable(custom != null ? custom : link != null ? link.drawable(host) : pm.getApplicationIcon(entry.pkg));
            }
            catch (Exception ignored) { icon.setImageResource(android.R.drawable.sym_def_app_icon); }
            row.addView(icon, new LayoutParams(dp(36), dp(36)));
            LinearLayout labelBox = new LinearLayout(host);
            labelBox.setOrientation(VERTICAL);
            TextView label = text(entry.label, 15, TEXT, false);
            label.setSingleLine(true);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            labelBox.addView(label);
            if (link != null) {
                TextView detail = text(link.typeLabel() + " · " + CustomLink.defaultLabel(link.url), 11, MUTED, false);
                detail.setSingleLine(true);
                detail.setEllipsize(android.text.TextUtils.TruncateAt.END);
                labelBox.addView(detail);
            } else if (!entry.installed) labelBox.addView(text("No instalada", 11, MUTED, false));
            LayoutParams lp = new LayoutParams(0, -2, 1);
            lp.leftMargin = dp(10);
            row.addView(labelBox, lp);

            if (chosen) {
                TextView edit = text("✎", 20, OrbitUtil.CYAN, true);
                edit.setGravity(Gravity.CENTER);
                edit.setContentDescription("Personalizar " + entry.label);
                edit.setOnClickListener(v -> showEntryEditor(entry));
                row.addView(edit, new LayoutParams(dp(36), dp(44)));
                labelBox.setOnClickListener(v -> showEntryEditor(entry));
                icon.setOnClickListener(v -> showEntryEditor(entry));
            }
            TextView action = text(chosen ? "−" : "+", 24, chosen ? MUTED : OrbitUtil.CYAN, true);
            action.setGravity(Gravity.CENTER);
            action.setBackground(shape(chosen ? BG : Color.rgb(15, 60, 78), STROKE, 12));
            action.setContentDescription((chosen ? "Quitar " : "Añadir ") + entry.label);
            action.setOnClickListener(v -> { if (chosen) removeApp(entry.pkg); else addApp(entry.pkg); });
            row.addView(action, new LayoutParams(dp(44), dp(44)));
            if (!chosen) row.setOnClickListener(v -> addApp(entry.pkg));
            return row;
        }
    }

    private ListView list() {
        ListView list = new ListView(host);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setItemsCanFocus(true);
        list.setBackground(shape(SURFACE, STROKE, 12));
        list.setPadding(dp(4), dp(4), dp(4), dp(4));
        list.setClipToPadding(true);
        list.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        return list;
    }

    private void addSection(TextView title) {
        LayoutParams p = new LayoutParams(-1, -2);
        p.topMargin = dp(12);
        p.bottomMargin = dp(4);
        addView(title, p);
    }

    private LinearLayout horizontal() {
        LinearLayout line = new LinearLayout(host);
        line.setOrientation(HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        return line;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView t = new TextView(host);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    private TextView button(String value, boolean primary) {
        TextView t = text(value, 13, primary ? BG : TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(shape(primary ? OrbitUtil.CYAN : SURFACE, primary ? OrbitUtil.CYAN : STROKE, 12));
        t.setClickable(true);
        t.setFocusable(true);
        return t;
    }

    private Drawable rowShape(boolean target, boolean chosen) {
        return shape(target ? Color.rgb(15, 63, 82) : SURFACE,
                target ? OrbitUtil.CYAN : SURFACE, 8);
    }

    private GradientDrawable shape(int fill, int stroke, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(radius));
        d.setStroke(dp(1), stroke);
        return d;
    }

    private int dp(float n) { return OrbitUtil.dp(host, n); }
    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) host.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(search.getWindowToken(), 0);
        search.clearFocus();
        requestFocus();
    }
}
