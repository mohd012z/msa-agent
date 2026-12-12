package com.ifxhelper.msa;

import android.content.Context;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class History extends SQLiteOpenHelper {
    record Turn(String question, String answer, boolean limited) {}
    record ModelHistory(String model, long count) {}
    List<ModelHistory> groups(){ArrayList<ModelHistory> out=new ArrayList<>();try(Cursor c=getReadableDatabase().rawQuery("SELECT model,COUNT(*) FROM turns GROUP BY model ORDER BY MAX(id) DESC LIMIT 200",null)){while(c.moveToNext())out.add(new ModelHistory(c.getString(0),c.getLong(1)));}return out;}
    History(Context context) { super(context,"msa-chat.db",null,1); }
    public void onCreate(SQLiteDatabase db) { db.execSQL("CREATE TABLE turns(id INTEGER PRIMARY KEY, model TEXT NOT NULL, q TEXT NOT NULL, a TEXT NOT NULL, limited INTEGER NOT NULL)"); }
    public void onUpgrade(SQLiteDatabase db,int oldVersion,int newVersion) { throw new IllegalStateException("Migration required"); }
    void append(String model,String q, RuntimePolicy.Result r) { ContentValues v=new ContentValues();v.put("model",model);v.put("q",q);v.put("a",r.text());v.put("limited",r.limited()?1:0);getWritableDatabase().insertOrThrow("turns",null,v); }
    List<Turn> recent(String model,int count) { ArrayList<Turn> out=new ArrayList<>();try(Cursor c=getReadableDatabase().query("turns",new String[]{"q","a","limited"},"model=?",new String[]{model},null,null,"id DESC",Integer.toString(count))) { while(c.moveToNext())out.add(new Turn(c.getString(0),c.getString(1),c.getInt(2)!=0)); } Collections.reverse(out); return out; }
    void clear(String model) { getWritableDatabase().delete("turns","model=?",new String[]{model}); }
}
