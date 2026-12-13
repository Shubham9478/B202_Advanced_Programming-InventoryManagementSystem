package com.inventory.model;

import java.time.Instant;

public record Sale(long id, String sku, String productName, int quantity, long unitPriceCents,
                   String soldBy, Instant soldAt) {
    public long totalCents() {
        return Math.multiplyExact(unitPriceCents, quantity);
    }
}
