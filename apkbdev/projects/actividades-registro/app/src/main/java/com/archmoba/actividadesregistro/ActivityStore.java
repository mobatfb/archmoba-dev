package com.archmoba.actividadesregistro;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.util.ArrayList;
import java.util.List;

/** Local, private activity database. No network or storage permissions required. */
final class ActivityStore extends SQLiteOpenHelper {
    static final class Entry {
        final long id;
        final String date, title, details;
        Entry(long id, String date, String title, String details) {
            this.id = id;
            this.date = date;
            this.title = title;
            this.details = details;
        }
    }

    ActivityStore(Context context) {
        super(context, "actividades.db", null, 1);
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE activities (id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "activity_date TEXT NOT NULL, title TEXT NOT NULL, details TEXT NOT NULL DEFAULT '')");
        db.execSQL("CREATE INDEX activities_date ON activities(activity_date, id)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        throw new IllegalStateException("Missing database migration: " + oldVersion + " -> " + newVersion);
    }

    long save(long id, String date, String title, String details) {
        ContentValues values = new ContentValues();
        values.put("activity_date", date);
        values.put("title", title);
        values.put("details", details);
        SQLiteDatabase db = getWritableDatabase();
        if (id == 0) return db.insertOrThrow("activities", null, values);
        if (db.update("activities", values, "id = ?", new String[]{Long.toString(id)}) != 1) {
            throw new IllegalStateException("Activity not found");
        }
        return id;
    }

    void delete(long id) {
        getWritableDatabase().delete("activities", "id = ?", new String[]{Long.toString(id)});
    }

    List<Entry> all() {
        List<Entry> entries = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().query("activities",
                new String[]{"id", "activity_date", "title", "details"},
                null, null, null, null, "activity_date DESC, id DESC")) {
            while (cursor.moveToNext()) {
                entries.add(new Entry(cursor.getLong(0), cursor.getString(1),
                        cursor.getString(2), cursor.getString(3)));
            }
        }
        return entries;
    }
}
