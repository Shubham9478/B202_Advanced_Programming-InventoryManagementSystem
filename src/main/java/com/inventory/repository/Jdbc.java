package com.inventory.repository;

import com.inventory.database.Database;
import com.inventory.exception.InventoryException;
import org.sqlite.SQLiteException;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

final class Jdbc {
    private final Database database;

    Jdbc(Database database) {
        this.database = database;
    }

    <T> List<T> query(String sql, RowMapper<T> mapper, Object... values) {
        try (Connection connection = database.open()) {
            return query(connection, sql, mapper, values);
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    int update(String sql, Object... values) {
        try (Connection connection = database.open()) {
            return update(connection, sql, values);
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    static <T> List<T> query(Connection connection, String sql, RowMapper<T> mapper,
                             Object... values) throws SQLException {
        try (PreparedStatement statement = prepare(connection, sql, values);
             ResultSet rows = statement.executeQuery()) {
            List<T> results = new ArrayList<>();
            while (rows.next()) {
                results.add(mapper.map(rows));
            }
            return results;
        }
    }

    static int update(Connection connection, String sql, Object... values) throws SQLException {
        try (PreparedStatement statement = prepare(connection, sql, values)) {
            return statement.executeUpdate();
        }
    }

    private static PreparedStatement prepare(Connection connection, String sql, Object[] values)
            throws SQLException {
        PreparedStatement statement = connection.prepareStatement(sql);
        try {
            for (int index = 0; index < values.length; index++) {
                statement.setObject(index + 1, values[index]);
            }
            return statement;
        } catch (SQLException exception) {
            statement.close();
            throw exception;
        }
    }

    static InventoryException failure(SQLException exception) {
        if (exception instanceof SQLiteException sqlite) {
            return switch (sqlite.getResultCode()) {
                case SQLITE_CONSTRAINT_UNIQUE ->
                        new InventoryException("The SKU or category name already exists.", exception);
                case SQLITE_CONSTRAINT_FOREIGNKEY ->
                        new InventoryException("The change conflicts with a linked record.", exception);
                case SQLITE_BUSY, SQLITE_LOCKED ->
                        new InventoryException("The database is busy. Try the operation again.", exception);
                default -> new InventoryException("Database operation failed.", exception);
            };
        }
        return new InventoryException("Database operation failed.", exception);
    }

    @FunctionalInterface
    interface RowMapper<T> {
        T map(ResultSet row) throws SQLException;
    }
}
