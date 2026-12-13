package com.inventory.model;

public final class Staff extends User {
    public Staff(String username) {
        super(username);
    }

    @Override
    public String getRole() {
        return "Staff";
    }

    @Override
    public boolean can(Permission permission) {
        return switch (permission) {
            case VIEW_INVENTORY, RECORD_SALE, VIEW_SALES -> true;
            case MANAGE_INVENTORY, EXPORT_INVENTORY -> false;
        };
    }
}
