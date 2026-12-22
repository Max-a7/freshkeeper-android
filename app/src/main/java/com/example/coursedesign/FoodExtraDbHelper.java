package com.example.coursedesign;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.HashMap;
import java.util.Map;

/**
 * 食品扩展信息数据库。
 *
 * 不修改原库存数据库。
 * 使用原 Food 的 ID 关联分类、购买日期和图片。
 */
public class FoodExtraDbHelper extends SQLiteOpenHelper {

    private static final String DB_NAME = "food_extra.db";
    private static final int DB_VERSION = 1;

    private static final String TABLE_NAME = "food_extra";

    public FoodExtraDbHelper(Context context) {
        super(context, DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL(
                "CREATE TABLE " + TABLE_NAME + " ("
                        + "food_id INTEGER PRIMARY KEY,"
                        + "category TEXT NOT NULL DEFAULT '其他',"
                        + "purchase_date TEXT NOT NULL DEFAULT '',"
                        + "image_uri TEXT NOT NULL DEFAULT ''"
                        + ")"
        );
    }

    @Override
    public void onUpgrade(
            SQLiteDatabase db,
            int oldVersion,
            int newVersion) {
        // 当前版本为 1，无需升级。
        // 以后增加字段时，在这里做非破坏性迁移。
    }

    public boolean saveExtra(
            long foodId,
            String category,
            String purchaseDate,
            String imageUri) {

        ContentValues values = new ContentValues();
        values.put("food_id", foodId);
        values.put("category", normalizeCategory(category));
        values.put("purchase_date", safeText(purchaseDate));
        values.put("image_uri", safeText(imageUri));

        long result = getWritableDatabase().insertWithOnConflict(
                TABLE_NAME,
                null,
                values,
                SQLiteDatabase.CONFLICT_REPLACE
        );

        return result != -1;
    }

    public int deleteExtra(long foodId) {
        return getWritableDatabase().delete(
                TABLE_NAME,
                "food_id = ?",
                new String[]{String.valueOf(foodId)}
        );
    }

    public Map<Long, ExtraInfo> getAllExtras() {
        Map<Long, ExtraInfo> result = new HashMap<>();

        try (Cursor cursor = getReadableDatabase().query(
                TABLE_NAME,
                new String[]{
                        "food_id",
                        "category",
                        "purchase_date",
                        "image_uri"
                },
                null,
                null,
                null,
                null,
                null
        )) {
            int idIndex = cursor.getColumnIndexOrThrow("food_id");
            int categoryIndex =
                    cursor.getColumnIndexOrThrow("category");
            int purchaseIndex =
                    cursor.getColumnIndexOrThrow("purchase_date");
            int imageIndex =
                    cursor.getColumnIndexOrThrow("image_uri");

            while (cursor.moveToNext()) {
                long foodId = cursor.getLong(idIndex);

                ExtraInfo info = new ExtraInfo(
                        cursor.getString(categoryIndex),
                        cursor.getString(purchaseIndex),
                        cursor.getString(imageIndex)
                );

                result.put(foodId, info);
            }
        }

        return result;
    }

    private static String safeText(String value) {
        return value == null ? "" : value;
    }

    private static String normalizeCategory(String value) {
        String category = safeText(value).trim();
        return category.isEmpty() ? "其他" : category;
    }

    public static class ExtraInfo {

        public final String category;
        public final String purchaseDate;
        public final String imageUri;

        public ExtraInfo(
                String category,
                String purchaseDate,
                String imageUri) {
            this.category = normalizeCategory(category);
            this.purchaseDate = safeText(purchaseDate);
            this.imageUri = safeText(imageUri);
        }
    }
}