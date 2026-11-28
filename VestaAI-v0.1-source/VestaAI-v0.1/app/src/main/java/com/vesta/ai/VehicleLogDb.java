package com.vesta.ai;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Local-only confirmed ECU samples. No GPS, VIN or Bluetooth address is stored. */
public final class VehicleLogDb extends SQLiteOpenHelper {
    private static final int DB_VERSION = 3;
    private static final int MAX_ROWS = 5000;
    public VehicleLogDb(Context ctx) { super(ctx, "vesta_readings.db", null, DB_VERSION); }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE samples (_id INTEGER PRIMARY KEY AUTOINCREMENT, timestamp_ms INTEGER NOT NULL, rpm REAL, coolant_c REAL, CHECK (rpm IS NOT NULL OR coolant_c IS NOT NULL))");
        db.execSQL("CREATE INDEX samples_time_idx ON samples(timestamp_ms)");
        createDtcTable(db);
        createServiceTable(db);
    }
    private static void createDtcTable(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS engine_dtc_reads (_id INTEGER PRIMARY KEY AUTOINCREMENT, timestamp_ms INTEGER NOT NULL, response_raw TEXT NOT NULL)");
    }
    private static void createServiceTable(SQLiteDatabase db){
        db.execSQL("CREATE TABLE IF NOT EXISTS service_notes (_id INTEGER PRIMARY KEY AUTOINCREMENT, timestamp_ms INTEGER NOT NULL, title TEXT NOT NULL, note TEXT NOT NULL, odometer_km INTEGER)");
    }
    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) createDtcTable(db);
        if (oldVersion < 3) createServiceTable(db);
    }

    public synchronized String mostRecentDtcRaw() {
        try (Cursor c=getReadableDatabase().rawQuery(
              "SELECT response_raw FROM engine_dtc_reads ORDER BY _id DESC LIMIT 1",null)) {
            return c.moveToFirst()?c.getString(0):null;
        }
    }
    public synchronized void addService(long whenMs,String title,String note,Long odometerKm) {
        if(title==null || title.trim().isEmpty()) throw new IllegalArgumentException("Укажите работу");
        ContentValues v=new ContentValues(); v.put("timestamp_ms",whenMs);
        v.put("title",title.trim()); v.put("note",note==null?"":note.trim());
        if(odometerKm==null)v.putNull("odometer_km");else v.put("odometer_km",odometerKm);
        getWritableDatabase().insertOrThrow("service_notes",null,v);
    }
    public synchronized String recentService(int limit){
        StringBuilder out=new StringBuilder();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT timestamp_ms,title,note,odometer_km FROM service_notes ORDER BY _id DESC LIMIT ?",new String[]{String.valueOf(limit)})){
            while(c.moveToNext()){
                out.append(time(c.getLong(0))).append(" · ").append(c.getString(1));
                if(!c.isNull(3))out.append(" · ").append(c.getLong(3)).append(" км");
                if(!c.getString(2).isEmpty())out.append(" · ").append(c.getString(2));
                out.append('\n');
            }
        }
        return out.length()==0?"Записей обслуживания пока нет.":out.toString();
    }

    public synchronized void addEngineDtcRaw(long timestampMs, String raw) {
        if (raw == null || raw.isEmpty()) return;
        ContentValues values=new ContentValues();
        values.put("timestamp_ms",timestampMs); values.put("response_raw",raw);
        SQLiteDatabase db=getWritableDatabase();
        db.insertOrThrow("engine_dtc_reads",null,values);
        db.execSQL("DELETE FROM engine_dtc_reads WHERE _id NOT IN (SELECT _id FROM engine_dtc_reads ORDER BY _id DESC LIMIT 100)");
    }
    public synchronized String latestEngineDtc(int limit) {
        StringBuilder out=new StringBuilder();
        try (Cursor c=getReadableDatabase().rawQuery("SELECT timestamp_ms,response_raw FROM engine_dtc_reads ORDER BY _id DESC LIMIT ?",new String[]{Integer.toString(limit)})) {
            while(c.moveToNext()) out.append(time(c.getLong(0))).append(" · RAW: ").append(c.getString(1)).append('\n');
        }
        return out.length()==0 ? "Пока нет подтверждённых ответов Mode 03." : out.toString();
    }

    public synchronized void add(long timestampMs, Double rpm, Double coolant) {
        if (rpm == null && coolant == null) return;
        ContentValues row = new ContentValues();
        row.put("timestamp_ms", timestampMs);
        if (rpm == null) row.putNull("rpm"); else row.put("rpm", rpm);
        if (coolant == null) row.putNull("coolant_c"); else row.put("coolant_c", coolant);
        SQLiteDatabase db = getWritableDatabase();
        db.insertOrThrow("samples", null, row);
        // Bounded retention: avoid silently filling the phone forever.
        db.execSQL("DELETE FROM samples WHERE _id NOT IN (SELECT _id FROM samples ORDER BY _id DESC LIMIT " + MAX_ROWS + ")");
    }
    private String time(long timestampMs) {
        return new SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.getDefault()).format(new Date(timestampMs));
    }
    public synchronized String latest(int limit) {
        StringBuilder out = new StringBuilder();
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT timestamp_ms, rpm, coolant_c FROM samples ORDER BY _id DESC LIMIT ?", new String[]{Integer.toString(limit)})) {
            while (c.moveToNext()) {
                out.append(time(c.getLong(0))).append("  •  ")
                   .append(c.isNull(1) ? "RPM —" : String.format(Locale.getDefault(),"%.0f об/мин", c.getDouble(1)))
                   .append("  •  ")
                   .append(c.isNull(2) ? "ОЖ —" : String.format(Locale.getDefault(),"%.0f °C", c.getDouble(2)))
                   .append('\n');
            }
        }
        return out.length()==0 ? "Пока нет записанных измерений. Подключитесь к ЭБУ." : out.toString();
    }
    public synchronized String csv(int limit) {
        StringBuilder out = new StringBuilder("timestamp_local,rpm,coolant_c\n");
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT timestamp_ms, rpm, coolant_c FROM (SELECT _id,timestamp_ms,rpm,coolant_c FROM samples ORDER BY _id DESC LIMIT ?) ORDER BY _id ASC", new String[]{Integer.toString(limit)})) {
            while (c.moveToNext()) {
                out.append(time(c.getLong(0))).append(',');
                if (!c.isNull(1)) out.append(String.format(Locale.US, "%.2f", c.getDouble(1)));
                out.append(',');
                if (!c.isNull(2)) out.append(String.format(Locale.US, "%.1f", c.getDouble(2)));
                out.append('\n');
            }
        }
        return out.toString();
    }
}
