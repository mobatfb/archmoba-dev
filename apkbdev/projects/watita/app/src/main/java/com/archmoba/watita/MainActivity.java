package com.archmoba.watita;

import android.app.Activity;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.drawable.BitmapDrawable;
import android.os.Bundle;
import android.widget.ImageView;

public final class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // Solo el vidrio usa Trama. El emblema conserva sus colores originales.
        ImageView emblema = findViewById(R.id.emblema);
        BitmapDrawable vidrio = (BitmapDrawable) emblema.getBackground().mutate();
        vidrio.getPaint().setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SCREEN));
    }
}
