package com.archmoba.robotruntime;
import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import org.json.*;

/** Local bounded journal of actions, not recordings, location, or transcripts. */
final class BodyJournal extends SQLiteOpenHelper{
    BodyJournal(Context c){super(c,"body-journal.db",null,1);}
    @Override public void onCreate(SQLiteDatabase db){db.execSQL("CREATE TABLE journal (id INTEGER PRIMARY KEY AUTOINCREMENT, t INTEGER NOT NULL, event TEXT NOT NULL, action TEXT NOT NULL)");}
    @Override public void onUpgrade(SQLiteDatabase db,int a,int b){}
    private int pendingTrim=0;
    synchronized void record(String event,String action){
        SQLiteDatabase db=getWritableDatabase();ContentValues v=new ContentValues();v.put("t",System.currentTimeMillis());v.put("event",event);v.put("action",action);db.insert("journal",null,v);
        if(++pendingTrim>=64){db.execSQL("DELETE FROM journal WHERE id <= (SELECT MAX(id)-20000 FROM journal)");pendingTrim=0;}
    }
    JSONArray recent(int count){JSONArray out=new JSONArray();try(Cursor c=getReadableDatabase().query("journal",new String[]{"t","event","action"},null,null,null,null,"id DESC",String.valueOf(Math.max(1,Math.min(count,200))))){while(c.moveToNext())out.put(new JSONObject().put("time",c.getLong(0)).put("event",c.getString(1)).put("action",c.getString(2)));}catch(Exception ignored){}return out;}
    void clear(){getWritableDatabase().delete("journal",null,null);}
}
