package com.inventory.util;

import com.inventory.exception.InventoryException;

import java.math.BigDecimal;

public final class Money {
    private Money() {
    }

    public static long parseCents(String text) {
        if (!text.matches("[0-9]{1,9}(\\.[0-9]{1,2})?")) {
            throw new InventoryException("Enter a price from 0 to 999999999.99 with at most two decimals.");
        }
        return new BigDecimal(text).movePointRight(2).longValueExact();
    }

    public static String format(long cents) {
        return BigDecimal.valueOf(cents, 2).toPlainString();
    }
}
