package com.inventory.model;

public final class Product {
    private final long id;
    private final String sku;
    private final String name;
    private final Category category;
    private final long unitPriceCents;
    private final int stock;
    private final int reorderLevel;
    private final long version;

    public Product(long id, String sku, String name, Category category, long unitPriceCents,
                   int stock, int reorderLevel, long version) {
        this.id = id;
        this.sku = sku;
        this.name = name;
        this.category = category;
        this.unitPriceCents = unitPriceCents;
        this.stock = stock;
        this.reorderLevel = reorderLevel;
        this.version = version;
    }

    public long getId() {
        return id;
    }

    public String getSku() {
        return sku;
    }

    public String getName() {
        return name;
    }

    public Category getCategory() {
        return category;
    }

    public long getUnitPriceCents() {
        return unitPriceCents;
    }

    public int getStock() {
        return stock;
    }

    public int getReorderLevel() {
        return reorderLevel;
    }

    public long getVersion() {
        return version;
    }

    public boolean isLowStock() {
        return stock <= reorderLevel;
    }
}
