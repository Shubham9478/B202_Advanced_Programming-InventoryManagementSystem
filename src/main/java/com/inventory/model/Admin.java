package com.inventory.model;

public final class Admin extends User {
    public Admin(String username) {
        super(username);
    }

    @Override
    public String getRole() {
        return "Administrator";
    }

    @Override
    public boolean can(Permission permission) {
        return true;
    }
}
