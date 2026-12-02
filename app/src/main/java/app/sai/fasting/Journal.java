package app.sai.fasting;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.database.sqlite.SQLiteStatement;
import java.util.ArrayList;
import java.util.List;

final class Journal extends SQLiteOpenHelper {
    Journal(Context context) { super(context, "sai.db", null, 4); }
    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE cycles (id INTEGER PRIMARY KEY, start INTEGER NOT NULL, end INTEGER, "
                + "hours INTEGER NOT NULL CHECK(hours BETWEEN 1 AND 23), history_deleted INTEGER NOT NULL DEFAULT 0, "
                + "CHECK(end IS NULL OR end >= start))");
        db.execSQL("CREATE UNIQUE INDEX one_active ON cycles ((1)) WHERE end IS NULL");
        createMealJournal(db);
    }
    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE cycles ADD COLUMN history_deleted INTEGER NOT NULL DEFAULT 0");
        }
        if (oldVersion < 3) createMealJournal(db);
        else if (oldVersion < 4) db.execSQL("ALTER TABLE meals ADD COLUMN db_foods TEXT NOT NULL DEFAULT '[]'");
    }
    private void createMealJournal(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE meals (id INTEGER PRIMARY KEY AUTOINCREMENT, eaten_at INTEGER NOT NULL, "
                + "foods TEXT NOT NULL, kcal INTEGER CHECK(kcal IS NULL OR kcal >= 0), db_foods TEXT NOT NULL DEFAULT '[]')");
        db.execSQL("CREATE INDEX meals_by_time ON meals(eaten_at DESC, id DESC)");
        db.execSQL("CREATE TABLE timer_state (slot INTEGER PRIMARY KEY CHECK(slot=1), last_id INTEGER NOT NULL, "
                + "active INTEGER NOT NULL CHECK(active IN (0,1)))");
        // Keep the existing timer, but historical fasting ends are not confirmed meal events.
        db.execSQL("INSERT INTO timer_state SELECT 1, COALESCE(MAX(id),0), CASE WHEN COUNT(*)>0 THEN 1 ELSE 0 END FROM cycles");
    }
    private static Cycle read(Cursor c) {
        return new Cycle(c.getLong(0), c.getLong(1), c.isNull(2) ? null : c.getLong(2), c.getInt(3));
    }
    Cycle latest() {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT id,start,end,hours FROM cycles JOIN timer_state "
                + "ON cycles.id=timer_state.last_id WHERE timer_state.active=1", null)) {
            return c.moveToFirst() ? read(c) : null;
        }
    }
    List<Cycle> historyPage(long beforeId, int limit) {
        List<Cycle> result = new ArrayList<>();
        String[] args = {String.valueOf(beforeId), String.valueOf(limit)};
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT id,start,end,hours FROM cycles WHERE end IS NOT NULL AND history_deleted=0 AND id < ? ORDER BY id DESC LIMIT ?", args)) {
            while (c.moveToNext()) result.add(read(c));
        }
        return result;
    }
    void start(long now, int hours) {
        ContentValues values = new ContentValues();
        values.put("start", now);
        values.put("hours", hours);
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            long nextId = DatabaseUtils.longForQuery(db, "SELECT last_id+1 FROM timer_state WHERE slot=1", null);
            values.put("id", nextId);
            if (db.insertWithOnConflict("cycles", null, values, SQLiteDatabase.CONFLICT_IGNORE) != -1) {
                db.execSQL("UPDATE timer_state SET last_id=?, active=1 WHERE slot=1", new Object[]{nextId});
                db.delete("cycles", "history_deleted=1", null);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }
    boolean finish(Cycle cycle, long now) {
        return finishWithMeal(cycle, now, "", null, "[]");
    }
    boolean finishWithMeal(Cycle cycle, long at, String foods, Integer kcal, String dbFoods) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues values = new ContentValues();
            long end = Math.max(cycle.start, at);
            values.put("end", end);
            String[] args = {String.valueOf(cycle.id), String.valueOf(cycle.start)};
            boolean changed = db.update("cycles", values, "id=? AND start=? AND end IS NULL", args) == 1;
            if (changed) db.insertOrThrow("meals", null, mealValues(end, foods, kcal, dbFoods));
            db.setTransactionSuccessful();
            return changed;
        } finally {
            db.endTransaction();
        }
    }
    boolean reset(Cycle expected) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            Cycle current = latest();
            if (current == null || current.id != expected.id || current.fasting() != expected.fasting()) return false;
            db.execSQL("UPDATE timer_state SET active=0 WHERE slot=1");
            db.delete("cycles","id=? AND (end IS NULL OR history_deleted=1)",new String[]{String.valueOf(current.id)});
            db.setTransactionSuccessful();
            return true;
        } finally {
            db.endTransaction();
        }
    }
    private static ContentValues mealValues(long at, String foods, Integer kcal, String dbFoods) {
        ContentValues values = new ContentValues();
        values.put("eaten_at", at);
        values.put("foods", foods);
        values.put("kcal", kcal);
        values.put("db_foods", dbFoods);
        return values;
    }
    boolean saveMeal(long id, long at, String foods, Integer kcal, String dbFoods) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues values = mealValues(at, foods, kcal, dbFoods);
        if (id == 0) return db.insertOrThrow("meals", null, values) > 0;
        return db.update("meals", values, "id=?", new String[]{String.valueOf(id)}) == 1;
    }
    int deleteMeals(long... ids) {
        SQLiteDatabase db=getWritableDatabase();
        db.beginTransaction();
        try (SQLiteStatement remove=db.compileStatement("DELETE FROM meals WHERE id=?")) {
            int count=0;
            for (long id:ids) {
                remove.bindLong(1,id);
                count+=remove.executeUpdateDelete();
            }
            db.setTransactionSuccessful();
            return count;
        } finally {
            db.endTransaction();
        }
    }
    List<Meal> meals(int limit) {
        List<Meal> result = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT id,eaten_at,foods,kcal,db_foods FROM meals "
                + "ORDER BY eaten_at DESC,id DESC LIMIT ?",new String[]{String.valueOf(limit)})) {
            while (c.moveToNext()) result.add(new Meal(c.getLong(0),c.getLong(1),c.getString(2),c.isNull(3)?null:c.getInt(3),c.getString(4)));
        }
        return result;
    }
    List<Long> mealTimes(long from, long until) {
        List<Long> result = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT eaten_at FROM meals WHERE eaten_at>=? AND eaten_at<? "
                + "ORDER BY eaten_at", new String[]{String.valueOf(from),String.valueOf(until)})) {
            while (c.moveToNext()) result.add(c.getLong(0));
        }
        return result;
    }
    void deleteHistory(long id) {
        SQLiteDatabase db = getWritableDatabase();
        String[] args = {String.valueOf(id)};
        db.beginTransaction();
        try {
            int removed = db.delete("cycles", "id=? AND end IS NOT NULL AND id NOT IN "
                    + "(SELECT last_id FROM timer_state WHERE active=1)", args);
            if (removed == 0) {
                // The latest meal still needs its start time and routine. Discard the fasting start now.
                db.execSQL("UPDATE cycles SET start=end, history_deleted=1 WHERE id=? AND end IS NOT NULL", args);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }
}
