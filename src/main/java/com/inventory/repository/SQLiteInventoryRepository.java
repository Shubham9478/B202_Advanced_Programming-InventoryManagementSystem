package com.inventory.repository;

import com.inventory.database.Database;
import com.inventory.exception.InventoryException;
import com.inventory.model.Category;
import com.inventory.model.Product;
import com.inventory.model.Sale;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public final class SQLiteInventoryRepository implements InventoryRepository {
    private static final String SELECT_PRODUCTS = """
            SELECT p.*, c.name AS category_name
            FROM products p JOIN categories c ON c.id = p.category_id
            """;
    private static final String SELECT_BY_SKU = SELECT_PRODUCTS + "WHERE p.sku = ?";
    private final Database database;
    private final Jdbc jdbc;

    public SQLiteInventoryRepository(Database database) {
        this.database = database;
        jdbc = new Jdbc(database);
    }

    @Override
    public List<Product> findProducts() {
        return jdbc.query(SELECT_PRODUCTS + "ORDER BY p.sku", SQLiteInventoryRepository::mapProduct);
    }

    @Override
    public Optional<Product> findProduct(String sku) {
        return jdbc.query(SELECT_BY_SKU, SQLiteInventoryRepository::mapProduct, sku).stream().findFirst();
    }

    @Override
    public void insertProduct(Product product) {
        jdbc.update("""
                INSERT INTO products (sku, name, category_id, unit_price_cents, stock, reorder_level)
                VALUES (?, ?, ?, ?, ?, ?)
                """, product.getSku(), product.getName(), product.getCategory().id(),
                product.getUnitPriceCents(), product.getStock(), product.getReorderLevel());
    }

    @Override
    public void updateProduct(Product product) {
        int updated = jdbc.update("""
                UPDATE products SET sku = ?, name = ?, category_id = ?, unit_price_cents = ?,
                                    stock = ?, reorder_level = ?, version = version + 1
                WHERE id = ? AND version = ?
                """, product.getSku(), product.getName(), product.getCategory().id(),
                product.getUnitPriceCents(), product.getStock(), product.getReorderLevel(),
                product.getId(), product.getVersion());
        checkProductVersion(updated);
    }

    @Override
    public void deleteProduct(Product product) {
        checkProductVersion(jdbc.update("DELETE FROM products WHERE id = ? AND version = ?",
                product.getId(), product.getVersion()));
    }

    private void checkProductVersion(int rows) {
        if (rows == 0) {
            throw new InventoryException("The product changed or was deleted. Look it up and try again.");
        }
    }

    @Override
    public List<Category> findCategories() {
        return jdbc.query("SELECT id, name FROM categories ORDER BY name", SQLiteInventoryRepository::mapCategory);
    }

    @Override
    public Optional<Category> findCategory(long id) {
        return jdbc.query("SELECT id, name FROM categories WHERE id = ?", SQLiteInventoryRepository::mapCategory,
                id).stream().findFirst();
    }

    @Override
    public void insertCategory(String name) {
        jdbc.update("INSERT INTO categories (name) VALUES (?)", name);
    }

    @Override
    public void renameCategory(long id, String name) {
        checkCategory(jdbc.update("UPDATE categories SET name = ? WHERE id = ?", name, id));
    }

    @Override
    public void deleteCategory(long id) {
        checkCategory(jdbc.update("DELETE FROM categories WHERE id = ?", id));
    }

    private void checkCategory(int rows) {
        if (rows == 0) {
            throw new InventoryException("Category not found.");
        }
    }

    @Override
    public Sale recordSale(String sku, int quantity, String username) {
        try (Connection connection = database.open()) {
            connection.setAutoCommit(false);
            try {
                Product product = Jdbc.query(connection, SELECT_BY_SKU, SQLiteInventoryRepository::mapProduct, sku)
                        .stream().findFirst().orElseThrow(() -> new InventoryException("Product not found."));
                int updated = Jdbc.update(connection, """
                        UPDATE products SET stock = stock - ?, version = version + 1
                        WHERE id = ? AND stock >= ?
                        """, quantity, product.getId(), quantity);
                if (updated == 0) {
                    throw new InventoryException("Insufficient stock. Available units: " + product.getStock() + ".");
                }

                Instant now = Instant.now();
                Sale sale = Jdbc.query(connection, """
                        INSERT INTO sales (sku, product_name, quantity, unit_price_cents, sold_by, sold_at)
                        VALUES (?, ?, ?, ?, ?, ?)
                        RETURNING *
                        """, SQLiteInventoryRepository::mapSale, product.getSku(), product.getName(),
                        quantity, product.getUnitPriceCents(), username, now.toString()).getFirst();
                connection.commit();
                return sale;
            } catch (SQLException | RuntimeException exception) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackFailure) {
                    exception.addSuppressed(rollbackFailure);
                }
                throw exception;
            }
        } catch (SQLException exception) {
            throw Jdbc.failure(exception);
        }
    }

    @Override
    public List<Sale> findSales() {
        return jdbc.query("SELECT * FROM sales ORDER BY id DESC", SQLiteInventoryRepository::mapSale);
    }

    private static Product mapProduct(ResultSet row) throws SQLException {
        Category category = new Category(row.getLong("category_id"), row.getString("category_name"));
        return new Product(row.getLong("id"), row.getString("sku"), row.getString("name"), category,
                row.getLong("unit_price_cents"), row.getInt("stock"), row.getInt("reorder_level"),
                row.getLong("version"));
    }

    private static Category mapCategory(ResultSet row) throws SQLException {
        return new Category(row.getLong("id"), row.getString("name"));
    }

    private static Sale mapSale(ResultSet row) throws SQLException {
        return new Sale(row.getLong("id"), row.getString("sku"), row.getString("product_name"),
                row.getInt("quantity"), row.getLong("unit_price_cents"), row.getString("sold_by"),
                Instant.parse(row.getString("sold_at")));
    }
}
