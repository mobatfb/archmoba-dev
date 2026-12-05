package com.archmoba.actividadesregistro;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.content.Context;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class MainActivity extends Activity {
    private static final int NAVY = Color.rgb(16,36,58);
    private static final int BLUE = Color.rgb(30,108,181);
    private static final int BG = Color.rgb(242,246,250);
    private static final int INK = Color.rgb(27,43,58);
    private static final int MUTED = Color.rgb(83,102,119);
    private static final Locale ES = new Locale("es","EC");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM 'de' yyyy", ES);

    private ActivityStore store;
    private LinearLayout list;
    private EditText search;
    private TextView count;
    private Button filter, share;
    private boolean todayOnly = false;
    private List<ActivityStore.Entry> visible = new ArrayList<>();

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        store = new ActivityStore(this);
        if (state != null) todayOnly = state.getBoolean("today", false);
        getWindow().setStatusBarColor(NAVY);
        getWindow().setNavigationBarColor(NAVY);
        LinearLayout root = column();
        root.setBackgroundColor(BG);
        root.setFocusableInTouchMode(true);
        setContentView(root);

        LinearLayout header = column();
        header.setBackgroundColor(NAVY);
        header.setPadding(dp(20),dp(19),dp(20),dp(18));
        header.addView(label("REGISTRO PERSONAL",11,Color.rgb(166,204,240),true));
        TextView heading = label("Registro de actividades",26,Color.WHITE,true);
        header.addView(heading);
        count = label("",13,Color.rgb(204,223,240),false);
        header.addView(count);
        root.addView(header);

        LinearLayout controls = column();
        controls.setPadding(dp(16),dp(14),dp(16),dp(6));
        Button add = button("+ Nueva actividad",BLUE,Color.WHITE);
        add.setOnClickListener(v -> edit(null));
        controls.addView(add, new LinearLayout.LayoutParams(-1,dp(50)));
        search = new EditText(this);
        search.setHint("Buscar por título o descripción");
        search.setTextSize(15);
        search.setSingleLine(true);
        search.setTextColor(INK);
        search.setHintTextColor(MUTED);
        search.setPadding(dp(14),0,dp(14),0);
        search.setBackground(rounded(Color.WHITE,12));
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(-1,dp(48));
        searchParams.topMargin = dp(10);
        controls.addView(search,searchParams);

        LinearLayout actions = new LinearLayout(this);
        filter = button("",Color.WHITE,BLUE);
        share = button("Compartir listado",Color.WHITE,BLUE);
        filter.setOnClickListener(v -> { todayOnly = !todayOnly; render(); });
        share.setOnClickListener(v -> shareList());
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0,dp(46),1);
        half.setMargins(0,dp(8),dp(4),0);
        actions.addView(filter,half);
        LinearLayout.LayoutParams other = new LinearLayout.LayoutParams(0,dp(46),1);
        other.setMargins(dp(4),dp(8),0,0);
        actions.addView(share,other);
        controls.addView(actions);
        root.addView(controls);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        list = column();
        list.setPadding(dp(16),dp(4),dp(16),dp(20));
        scroll.addView(list);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            @Override public void onTextChanged(CharSequence s,int start,int before,int count) { render(); }
            @Override public void afterTextChanged(Editable s) {}
        });
        if (state != null) search.setText(state.getString("search",""));
        root.requestFocus();
        render();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putBoolean("today",todayOnly);
        out.putString("search",search.getText().toString());
        super.onSaveInstanceState(out);
    }

    @Override protected void onDestroy() {
        if (store != null) store.close();
        super.onDestroy();
    }

    private void render() {
        list.removeAllViews();
        String q = search.getText().toString().trim().toLowerCase(ES);
        String today = LocalDate.now().toString();
        List<ActivityStore.Entry> all = store.all();
        visible = new ArrayList<>();
        for (ActivityStore.Entry item : all) {
            if (todayOnly && !item.date.equals(today)) continue;
            if (!q.isEmpty() && !(item.title+" "+item.details+" "+item.date).toLowerCase(ES).contains(q)) continue;
            visible.add(item);
        }
        count.setText(visible.size()+" de "+all.size()+" actividades registradas");
        filter.setText(todayOnly ? "Hoy · Ver todas" : "Todas · Ver hoy");
        share.setEnabled(!visible.isEmpty());
        if (visible.isEmpty()) {
            TextView empty = label(all.isEmpty() ? "Aún no tienes actividades.\nPulsa + Nueva actividad para comenzar."
                    : "No hay actividades que coincidan con el filtro.",15,MUTED,false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(12),dp(40),dp(12),dp(24));
            list.addView(empty);
            return;
        }
        String previous = "";
        for (ActivityStore.Entry item : visible) {
            if (!item.date.equals(previous)) {
                TextView day = label(formatDate(item.date),13,MUTED,true);
                day.setPadding(dp(4),dp(12),0,dp(8));
                list.addView(day);
                previous = item.date;
            }
            LinearLayout card = column();
            card.setBackground(rounded(Color.WHITE,14));
            card.setPadding(dp(16),dp(13),dp(16),dp(8));
            card.addView(label(item.title,17,INK,true));
            if (!item.details.isEmpty()) {
                TextView details = label(item.details,14,MUTED,false);
                details.setPadding(0,dp(7),0,dp(6));
                card.addView(details);
            }
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.END);
            Button edit = button("Editar",Color.WHITE,BLUE);
            edit.setOnClickListener(v -> edit(item));
            row.addView(edit);
            Button del = button("Eliminar",Color.WHITE,Color.rgb(168,45,56));
            del.setOnClickListener(v -> confirmDelete(item));
            row.addView(del);
            card.addView(row);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1,-2);
            p.bottomMargin = dp(8);
            list.addView(card,p);
        }
    }

    private void edit(ActivityStore.Entry item) {
        final LocalDate[] date = {item == null ? LocalDate.now() : LocalDate.parse(item.date)};
        LinearLayout fields = column();
        fields.setPadding(dp(22),dp(8),dp(22),dp(10));
        fields.addView(label("Fecha",13,MUTED,true));
        Button dateButton = button(formatDate(date[0].toString()),BG,BLUE);
        dateButton.setOnClickListener(v -> new DatePickerDialog(this,(picker,y,m,d) -> {
            date[0] = LocalDate.of(y,m+1,d);
            dateButton.setText(formatDate(date[0].toString()));
        },date[0].getYear(),date[0].getMonthValue()-1,date[0].getDayOfMonth()).show());
        fields.addView(dateButton,new LinearLayout.LayoutParams(-1,-2));
        TextView titleLabel = label("Título de la actividad *",13,MUTED,true);
        titleLabel.setPadding(0,dp(12),0,0);
        fields.addView(titleLabel);
        EditText title = new EditText(this);
        title.setTextColor(INK);
        title.setHint("Ej. Reunión de trabajo");
        title.setSingleLine(true);
        title.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(180)});
        if (item != null) title.setText(item.title);
        fields.addView(title);
        TextView detailsLabel = label("Descripción / observaciones",13,MUTED,true);
        detailsLabel.setPadding(0,dp(10),0,0);
        fields.addView(detailsLabel);
        EditText details = new EditText(this);
        details.setTextColor(INK);
        details.setHint("Escribe los detalles de la actividad");
        details.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        details.setGravity(Gravity.TOP | Gravity.START);
        details.setMinLines(4);
        details.setMaxLines(8);
        details.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(10000)});
        if (item != null) details.setText(item.details);
        fields.addView(details);
        ScrollView sc = new ScrollView(this);
        sc.addView(fields);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(item == null ? "Nueva actividad" : "Editar actividad")
                .setView(sc).setNegativeButton("Cancelar",null)
                .setPositiveButton("Guardar",null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = title.getText().toString().trim();
            if (name.isEmpty()) {
                title.setError("Escribe un título");
                title.requestFocus();
                return;
            }
            try {
                store.save(item == null ? 0 : item.id,date[0].toString(),name,details.getText().toString().trim());
                dialog.dismiss();
                search.setText("");
                if (!date[0].equals(LocalDate.now())) todayOnly = false;
                render();
                Toast.makeText(this,"Actividad guardada",Toast.LENGTH_SHORT).show();
            } catch (RuntimeException e) {
                Toast.makeText(this,"No se pudo guardar. Inténtalo nuevamente.",Toast.LENGTH_LONG).show();
            }
        });
    }

    private void confirmDelete(ActivityStore.Entry item) {
        new AlertDialog.Builder(this).setTitle("Eliminar actividad")
                .setMessage("¿Deseas eliminar “"+item.title+"”? Esta acción no se puede deshacer.")
                .setNegativeButton("Cancelar",null)
                .setPositiveButton("Eliminar",(dialog,which) -> {
                    try { store.delete(item.id); render(); }
                    catch (RuntimeException e) { Toast.makeText(this,"No se pudo eliminar.",Toast.LENGTH_LONG).show(); }
                }).show();
    }

    private void shareList() {
        if (visible.isEmpty()) return;
        StringBuilder out = new StringBuilder("REGISTRO DE ACTIVIDADES\n");
        String previous = "";
        for (ActivityStore.Entry item : visible) {
            if (!previous.equals(item.date)) {
                out.append("\n").append(formatDate(item.date)).append("\n");
                previous = item.date;
            }
            out.append("• ").append(item.title).append("\n");
            if (!item.details.isEmpty()) out.append(item.details).append("\n");
        }
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_TEXT,out.toString());
        startActivity(Intent.createChooser(intent,"Compartir actividades"));
    }

    private String formatDate(String iso) {
        String s = DATE.format(LocalDate.parse(iso));
        return s.substring(0,1).toUpperCase(ES)+s.substring(1);
    }
    private int dp(float n) { return Math.round(n*getResources().getDisplayMetrics().density); }
    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }
    private TextView label(String s,int sp,int color,boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        return t;
    }
    private GradientDrawable rounded(int color,int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }
    private Button button(String s,int bg,int fg) {
        Button b = new Button(this);
        b.setText(s);
        b.setTextSize(14);
        b.setAllCaps(false);
        b.setTextColor(fg);
        b.setMinHeight(dp(44));
        b.setMinimumHeight(dp(44));
        b.setPadding(dp(12),dp(6),dp(12),dp(6));
        b.setBackground(rounded(bg,12));
        return b;
    }
}
