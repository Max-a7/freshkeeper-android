package com.example.coursedesign;

public class Food {

    private final long id;
    private final String name;
    private final double quantity;
    private final String unit;
    private final String storage;
    private final String expiryDate;

    private final String category;
    private final String purchaseDate;
    private final String photoUri;

    /**
     * 兼容旧代码的构造方法。
     */
    public Food(
            long id,
            String name,
            double quantity,
            String unit,
            String storage,
            String expiryDate) {

        this(
                id,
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
     * 包含全部字段的构造方法。
     *
     * purchaseDate 为空：尚未填写购买日期。
     * photoUri 为空：尚未选择图片。
     */
    public Food(
            long id,
            String name,
            double quantity,
            String unit,
            String storage,
            String expiryDate,
            String category,
            String purchaseDate,
            String photoUri) {

        this.id = id;
        this.name = name;
        this.quantity = quantity;
        this.unit = unit;
        this.storage = storage;
        this.expiryDate = expiryDate;

        this.category =
                category == null || category.trim().isEmpty()
                        ? "未分类"
                        : category.trim();

        this.purchaseDate =
                purchaseDate == null
                        ? ""
                        : purchaseDate.trim();

        this.photoUri =
                photoUri == null
                        ? ""
                        : photoUri.trim();
    }

    public long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public double getQuantity() {
        return quantity;
    }

    public String getUnit() {
        return unit;
    }

    public String getStorage() {
        return storage;
    }

    public String getExpiryDate() {
        return expiryDate;
    }

    public String getCategory() {
        return category;
    }

    public String getPurchaseDate() {
        return purchaseDate;
    }

    public String getPhotoUri() {
        return photoUri;
    }
}