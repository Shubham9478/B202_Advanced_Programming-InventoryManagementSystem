package com.inventory.repository;

import com.inventory.database.Database;
import com.inventory.model.Admin;
import com.inventory.model.Staff;
import com.inventory.model.User;

import java.sql.SQLException;
import java.util.Optional;

public final class UserRepository {
    private final Jdbc jdbc;

    public UserRepository(Database database) {
        jdbc = new Jdbc(database);
    }

    public boolean hasAccounts() {
        return !jdbc.query("SELECT 1 FROM users LIMIT 1", row -> row.getInt(1)).isEmpty();
    }

    public boolean createInitialAccounts(String adminHash, String staffHash) {
        return jdbc.update("""
                INSERT INTO users (username, password_hash, role)
                VALUES ('admin', ?, 'ADMIN'), ('staff', ?, 'STAFF')
                ON CONFLICT(username) DO NOTHING
                """, adminHash, staffHash) == 2;
    }

    public Optional<Account> find(String username) {
        return jdbc.query("SELECT username, password_hash, role FROM users WHERE username = ?",
                row -> {
                    String name = row.getString("username");
                    User user = switch (row.getString("role")) {
                        case "ADMIN" -> new Admin(name);
                        case "STAFF" -> new Staff(name);
                        default -> throw new SQLException("Unknown account role.");
                    };
                    return new Account(user, row.getString("password_hash"));
                }, username).stream().findFirst();
    }

    public record Account(User user, String passwordHash) {
    }
}
