package com.inventory.service;

import com.inventory.exception.InventoryException;
import com.inventory.model.User;
import com.inventory.repository.UserRepository;
import com.inventory.util.PasswordHasher;

public final class AuthService {
    private static final int MAX_PASSWORD_LENGTH = 128;
    private final UserRepository users;
    private final PasswordHasher hasher = new PasswordHasher();

    public AuthService(UserRepository users) {
        this.users = users;
    }

    public boolean needsSetup() {
        return !users.hasAccounts();
    }

    public void setup(char[] adminPassword, char[] staffPassword) {
        validatePassword(adminPassword);
        validatePassword(staffPassword);
        if (!users.createInitialAccounts(hasher.hash(adminPassword), hasher.hash(staffPassword))) {
            throw new InventoryException("Initial accounts already exist. Use the existing passwords to log in.");
        }
    }

    public void validatePassword(char[] password) {
        if (password.length < 8 || password.length > MAX_PASSWORD_LENGTH) {
            throw new InventoryException("Enter a password of 8 to 128 characters.");
        }
    }

    public User login(String username, char[] password) {
        if (password.length <= MAX_PASSWORD_LENGTH) {
            return users.find(username.strip())
                    .filter(account -> hasher.matches(password, account.passwordHash()))
                    .map(UserRepository.Account::user)
                    .orElseThrow(() -> new InventoryException("Invalid username or password."));
        }
        throw new InventoryException("Invalid username or password.");
    }
}
