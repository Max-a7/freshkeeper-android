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
                + "expiry_date TEXT NOT NULL,"
                + "category TEXT NOT NULL DEFAULT '未分类',"
                + "purchase_date TEXT NOT NULL DEFAULT '',"
                + "photo_uri TEXT NOT NULL DEFAULT ''"
                + ")";

        db.execSQL(sql);
    }

    @Override
    public void onUpgrade(
            SQLiteDatabase db,
            int oldVersion,
            int newVersion) {

        if (oldVersion < 2) {

            addColumnIfMissing(
                    db,
                    "category",
                    "TEXT NOT NULL DEFAULT '未分类'"
            );

            addColumnIfMissing(
                    db,
                    "purchase_date",
                    "TEXT NOT NULL DEFAULT ''"
            );

            addColumnIfMissing(
                    db,
                    "photo_uri",
                    "TEXT NOT NULL DEFAULT ''"
            );
        }
    }

    /**
     * 升级数据库时，仅添加尚不存在的字段。
     */
    private void addColumnIfMissing(
            SQLiteDatabase db,
            String columnName,
            String columnDefinition) {

        if (!columnExists(db, columnName)) {
            db.execSQL(
                    "ALTER TABLE " + TABLE_FOOD
                            + " ADD COLUMN " + columnName
                            + " " + columnDefinition
            );
        }
    }

    /**
     * 检查 food 表中是否存在指定字段。
     */
    private boolean columnExists(
            SQLiteDatabase db,
            String columnName) {

        try (Cursor cursor = db.rawQuery(
                "PRAGMA table_info(" + TABLE_FOOD + ")",
                null
        )) {

            int nameIndex = cursor.getColumnIndexOrThrow("name");

            while (cursor.moveToNext()) {
                if (columnName.equals(cursor.getString(nameIndex))) {
                    return true;
                }
            }
        }

        return false;
    }

    /**
     * 兼容旧页面的添加方法。
     * 新字段使用默认值。
     */
    public long insertFood(
            String name,
            double quantity,
            String unit,
            String storage,
            String expiryDate) {

        return insertFood(
                name,
                quantity,
                unit,
                storage,
                expiryDate,
                "未分类",
                "",
                ""
        );
    }

    /**
     * 完整添加方法，支持分类、购买日期和图片 URI。
     */
    public long insertFood(
            String name,
            double quantity,
            String unit,
            String storage,
            String expiryDate,
            String category,
            String purchaseDate,
            String photoUri) {

        SQLiteDatabase db = getWritableDatabase();

        ContentValues values = buildBasicValues(
                name,
                quantity,
                unit,
                storage,
                expiryDate
        );

        putExtendedValues(
                values,
                category,
                purchaseDate,
                photoUri
        );

        return db.insert(TABLE_FOOD, null, values);
    }

    /**
     * 读取全部食品。
     * 有效的 yyyy-MM-dd 日期可以直接按文本排序。
     * 首页如另有日期异常排序逻辑，以首页最终排序为准。
     */
    public List<Food> getAllFoods() {

        List<Food> foods = new ArrayList<>();

        SQLiteDatabase db = getReadableDatabase();

        try (Cursor cursor = db.query(
                TABLE_FOOD,
                null,
                null,
                null,
                null,
                null,
                "expiry_date ASC, _id DESC"
        )) {

            int idIndex =
                    cursor.getColumnIndexOrThrow("_id");

            int nameIndex =
                    cursor.getColumnIndexOrThrow("name");

            int quantityIndex =
                    cursor.getColumnIndexOrThrow("quantity");

            int unitIndex =
                    cursor.getColumnIndexOrThrow("unit");

            int storageIndex =
                    cursor.getColumnIndexOrThrow("storage");

            int expiryIndex =
                    cursor.getColumnIndexOrThrow("expiry_date");

            int categoryIndex =
                    cursor.getColumnIndexOrThrow("category");

            int purchaseIndex =
                    cursor.getColumnIndexOrThrow("purchase_date");

            int photoIndex =
                    cursor.getColumnIndexOrThrow("photo_uri");

            while (cursor.moveToNext()) {

                Food food = new Food(
                        cursor.getLong(idIndex),
                        cursor.getString(nameIndex),
                        cursor.getDouble(quantityIndex),
                        cursor.getString(unitIndex),
                        cursor.getString(storageIndex),
                        cursor.getString(expiryIndex),
                        cursor.getString(categoryIndex),
                        cursor.getString(purchaseIndex),
                        cursor.getString(photoIndex)
                );

                foods.add(food);
            }
        }

        return foods;
    }

    /**
     * 兼容旧页面的更新方法。
     *
     * 只修改基本字段，不覆盖分类、购买日期和图片 URI。
     */
    public int updateFood(
            long foodId,
            String name,
            double quantity,
            String unit,
            String storage,
            String expiryDate) {

        SQLiteDatabase db = getWritableDatabase();

        ContentValues values = buildBasicValues(
                name,
                quantity,
                unit,
                storage,
                expiryDate
        );

        return db.update(
                TABLE_FOOD,
                values,
                "_id = ?",
                new String[]{String.valueOf(foodId)}
        );
    }

    /**
     * 完整更新方法。
     *
     * 注意：此方法会更新全部扩展字段。
     * 编辑页面应先回填旧值，避免无意清空已有信息。
     */
    public int updateFood(
            long foodId,
            String name,
            double quantity,
            String unit,
            String storage,
            String expiryDate,
            String category,
            String purchaseDate,
            String photoUri) {

        SQLiteDatabase db = getWritableDatabase();

        ContentValues values = buildBasicValues(
                name,
                quantity,
                unit,
                storage,
                expiryDate
        );

        putExtendedValues(
                values,
                category,
                purchaseDate,
                photoUri
        );

        return db.update(
                TABLE_FOOD,
                values,
                "_id = ?",
                new String[]{String.valueOf(foodId)}
        );
    }

    public int deleteFood(long foodId) {

        SQLiteDatabase db = getWritableDatabase();

        return db.delete(
                TABLE_FOOD,
                "_id = ?",
                new String[]{String.valueOf(foodId)}
        );
    }

    private ContentValues buildBasicValues(
            String name,
            double quantity,
            String unit,
            String storage,
            String expiryDate) {

        ContentValues values = new ContentValues();

        values.put("name", name);
        values.put("quantity", quantity);
        values.put("unit", unit);
        values.put("storage", storage);
        values.put("expiry_date", expiryDate);

        return values;
    }

    private void putExtendedValues(
            ContentValues values,
            String category,
            String purchaseDate,
            String photoUri) {

        String safeCategory =
                category == null || category.trim().isEmpty()
                        ? "未分类"
                        : category.trim();

        String safePurchaseDate =
                purchaseDate == null
                        ? ""
                        : purchaseDate.trim();

        String safePhotoUri =
                photoUri == null
                        ? ""
                        : photoUri.trim();

        values.put("category", safeCategory);
        values.put("purchase_date", safePurchaseDate);
        values.put("photo_uri", safePhotoUri);
    }
}