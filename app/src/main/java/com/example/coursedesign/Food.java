package com.example.coursedesign;

public class Food {

    private final long id;
    private final String name;
    private final double quantity;
    private final String unit;
    private final String storage;
    private final String expiryDate;

    public Food(long id,
                String name,
                double quantity,
                String unit,
                String storage,
                String expiryDate) {

        this.id = id;
        this.name = name;
        this.quantity = quantity;
        this.unit = unit;
        this.storage = storage;
        this.expiryDate = expiryDate;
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
}
