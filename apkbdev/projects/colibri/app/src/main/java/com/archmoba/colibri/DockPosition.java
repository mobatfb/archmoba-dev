package com.archmoba.colibri;

/** Coordenadas relativas e independientes del tamaño de pantalla. */
final class DockPosition {
    static final String PREFS = "orbit_panel_position";
    static final String LEGACY_Y = "vertical_offset_dp";
    static final String X = "anchor_x_fraction";
    static final String Y = "anchor_y_fraction";

    static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    static float fraction(int pixel, int min, int max) {
        return max <= min ? 0f : (float) (clamp(pixel, min, max) - min) / (max - min);
    }

    static int pixel(float fraction, int min, int max) {
        if (!Float.isFinite(fraction)) fraction = 0.5f;
        return min + Math.round(Math.max(0f, Math.min(1f, fraction)) * Math.max(0, max - min));
    }

    private DockPosition() {}
}
