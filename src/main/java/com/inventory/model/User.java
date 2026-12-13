package com.inventory.model;

import com.inventory.exception.InventoryException;

public abstract class User {
    private final String username;

    protected User(String username) {
        this.username = username;
    }

    public String getUsername() {
        return username;
    }

    public abstract String getRole();

    public abstract boolean can(Permission permission);

    public final void require(Permission permission) {
        if (!can(permission)) {
            throw new InventoryException("This action requires administrator access.");
        }
    }
}
