package com.inventory.database;

import org.sqlite.SQLiteConfig;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

public final class Database {
    private final Path file;
    private final SQLiteConfig config = new SQLiteConfig();

    public Database(Path file) {
        this.file = file.toAbsolutePath();
        config.enforceForeignKeys(true);
        config.setBusyTimeout(5_000);
        config.setTransactionMode(SQLiteConfig.TransactionMode.IMMEDIATE);
    }

    public Connection open() throws SQLException {
        return DriverManager.getConnection("jdbc:sqlite:" + file, config.toProperties());
    }

    public void initialize() throws IOException, SQLException {
        Files.createDirectories(file.getParent());
        try (var schema = Database.class.getResourceAsStream("/schema.sql")) {
            if (schema == null) {
                throw new IOException("The database schema is missing.");
            }
            String sql = new String(schema.readAllBytes(), StandardCharsets.UTF_8);
            try (Connection connection = open(); var statement = connection.createStatement()) {
                connection.setAutoCommit(false);
                for (String definition : sql.split(";")) {
                    if (!definition.isBlank()) {
                        statement.executeUpdate(definition);
                    }
                }
                connection.commit();
            }
        }
    }
}
