package com.example.coursedesign;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

public class FoodDbHelper extends SQLiteOpenHelper {

    private static final String DATABASE_NAME = "freshkeeper.db";
    private static final int DATABASE_VERSION = 2;

    private static final String TABLE_FOOD = "food";

    public FoodDbHelper(Context context) {
        super(context, DATABASE_NAME, null, DATABASE_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        String sql = "CREATE TABLE " + TABLE_FOOD + " ("
                + "_id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "name TEXT NOT NULL,"
                + "quantity REAL NOT NULL CHECK(quantity > 0),"
                + "unit TEXT NOT NULL,"
                + "storage TEXT NOT NULL,"
                + "expiry_date TEXT NOT NULL"
                + ")";

        db.execSQL(sql);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db,
                          int oldVersion,
                          int newVersion) {
        // 当前数据库版本为 1。
        // 后续增加字段或数据表时，在这里编写保留原有数据的升级逻辑。
    }

    public long insertFood(String name,
                           double quantity,
                           String unit,
                           String storage,
                           String expiryDate) {

        SQLiteDatabase db = getWritableDatabase();

        ContentValues values = new ContentValues();
        values.put("name", name);
        values.put("quantity", quantity);
        values.put("unit", unit);
        values.put("storage", storage);
        values.put("expiry_date", expiryDate);

        return db.insert(TABLE_FOOD, null, values);
    }

    public List<Food> getAllFoods() {

        List<Food> foods = new ArrayList<>();

        SQLiteDatabase db = getReadableDatabase();

        // 日期统一为 yyyy-MM-dd，文本排序即可得到日期先后顺序。
        try (Cursor cursor = db.query(
                TABLE_FOOD,
                null,
                null,
                null,
                null,
                null,
                "expiry_date ASC, _id DESC"
        )) {

            int idIndex = cursor.getColumnIndexOrThrow("_id");
            int nameIndex = cursor.getColumnIndexOrThrow("name");
            int quantityIndex =
                    cursor.getColumnIndexOrThrow("quantity");
            int unitIndex = cursor.getColumnIndexOrThrow("unit");
            int storageIndex =
                    cursor.getColumnIndexOrThrow("storage");
            int expiryIndex =
                    cursor.getColumnIndexOrThrow("expiry_date");

            while (cursor.moveToNext()) {

                Food food = new Food(
                        cursor.getLong(idIndex),
                        cursor.getString(nameIndex),
                        cursor.getDouble(quantityIndex),
                        cursor.getString(unitIndex),
                        cursor.getString(storageIndex),
                        cursor.getString(expiryIndex)
                );

                foods.add(food);
            }
        }

        return foods;
    }

    public int deleteFood(long foodId) {

        SQLiteDatabase db = getWritableDatabase();

        return db.delete(
                TABLE_FOOD,
                "_id = ?",
                new String[]{String.valueOf(foodId)}
        );
    }
    public int updateFood(long foodId,
                          String name,
                          double quantity,
                          String unit,
                          String storage,
                          String expiryDate) {

        SQLiteDatabase db = getWritableDatabase();

        ContentValues values = new ContentValues();

        values.put("name", name);
        values.put("quantity", quantity);
        values.put("unit", unit);
        values.put("storage", storage);
        values.put("expiry_date", expiryDate);

        return db.update(
                TABLE_FOOD,
                values,
                "_id = ?",
                new String[]{String.valueOf(foodId)}
        );
    }
}