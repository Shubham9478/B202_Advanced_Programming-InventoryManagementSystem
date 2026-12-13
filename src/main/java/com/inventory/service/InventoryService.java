package com.inventory.service;

import com.inventory.exception.InventoryException;
import com.inventory.model.Category;
import com.inventory.model.Product;
import com.inventory.model.Sale;
import com.inventory.model.User;
import com.inventory.repository.InventoryRepository;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.inventory.model.Permission.EXPORT_INVENTORY;
import static com.inventory.model.Permission.MANAGE_INVENTORY;
import static com.inventory.model.Permission.RECORD_SALE;
import static com.inventory.model.Permission.VIEW_INVENTORY;
import static com.inventory.model.Permission.VIEW_SALES;

public final class InventoryService {
    private static final int MAX_STOCK = 1_000_000;
    private final InventoryRepository repository;

    public InventoryService(InventoryRepository repository) {
        this.repository = repository;
    }

    public Dashboard dashboard(User user) {
        user.require(VIEW_INVENTORY);
        List<Product> products = repository.findProducts();
        Map<String, Long> unitsByCategory = new HashMap<>();
        long totalUnits = 0;
        int lowStock = 0;
        for (Product product : products) {
            totalUnits += product.getStock();
            unitsByCategory.merge(product.getCategory().name(), (long) product.getStock(), Long::sum);
            if (product.isLowStock()) {
                lowStock++;
            }
        }
        return new Dashboard(products.size(), totalUnits, lowStock, Map.copyOf(unitsByCategory));
    }

    public List<Product> search(User user, String keyword, long categoryId) {
        user.require(VIEW_INVENTORY);
        if (categoryId != 0) {
            requireCategory(categoryId);
        }
        String query = keyword.strip().toLowerCase(Locale.ROOT);
        return repository.findProducts().stream()
                .filter(product -> categoryId == 0 || product.getCategory().id() == categoryId)
                .filter(product -> product.getSku().toLowerCase(Locale.ROOT).contains(query)
                        || product.getName().toLowerCase(Locale.ROOT).contains(query))
                .toList();
    }

    public List<Product> lowStock(User user) {
        user.require(VIEW_INVENTORY);
        return repository.findProducts().stream().filter(Product::isLowStock).toList();
    }

    public Product product(User user, String sku) {
        user.require(VIEW_INVENTORY);
        return repository.findProduct(normalizeSku(sku))
                .orElseThrow(() -> new InventoryException("Product not found."));
    }

    public void addProduct(User user, ProductDetails details) {
        user.require(MANAGE_INVENTORY);
        repository.insertProduct(validateProduct(details, 0, 0));
    }

    public void updateProduct(User user, Product original, ProductDetails details) {
        user.require(MANAGE_INVENTORY);
        repository.updateProduct(validateProduct(details, original.getId(), original.getVersion()));
    }

    public void deleteProduct(User user, Product product) {
        user.require(MANAGE_INVENTORY);
        repository.deleteProduct(product);
    }

    public List<Category> categories(User user) {
        user.require(VIEW_INVENTORY);
        return repository.findCategories();
    }

    public void addCategory(User user, String name) {
        user.require(MANAGE_INVENTORY);
        repository.insertCategory(validateText(name, "Category name", 40));
    }

    public void renameCategory(User user, long id, String name) {
        user.require(MANAGE_INVENTORY);
        repository.renameCategory(id, validateText(name, "Category name", 40));
    }

    public void deleteCategory(User user, long id) {
        user.require(MANAGE_INVENTORY);
        if (repository.findProducts().stream().anyMatch(product -> product.getCategory().id() == id)) {
            throw new InventoryException("Move or delete the products in this category before deleting it.");
        }
        repository.deleteCategory(id);
    }

    public Sale recordSale(User user, String sku, int quantity) {
        user.require(RECORD_SALE);
        if (quantity < 1 || quantity > MAX_STOCK) {
            throw new InventoryException("Sale quantity must be between 1 and " + MAX_STOCK + ".");
        }
        return repository.recordSale(normalizeSku(sku), quantity, user.getUsername());
    }

    public List<Sale> sales(User user) {
        user.require(VIEW_SALES);
        return repository.findSales();
    }

    public List<Product> exportProducts(User user) {
        user.require(EXPORT_INVENTORY);
        return repository.findProducts();
    }

    private Product validateProduct(ProductDetails details, long id, long version) {
        String sku = normalizeSku(details.sku());
        String name = validateText(details.name(), "Product name", 60);
        if (details.unitPriceCents() < 0 || details.unitPriceCents() > 99_999_999_999L) {
            throw new InventoryException("Price must be between 0 and 999999999.99.");
        }
        if (details.stock() < 0 || details.stock() > MAX_STOCK
                || details.reorderLevel() < 0 || details.reorderLevel() > MAX_STOCK) {
            throw new InventoryException("Stock and reorder level must be between 0 and " + MAX_STOCK + ".");
        }
        return new Product(id, sku, name, requireCategory(details.categoryId()), details.unitPriceCents(),
                details.stock(), details.reorderLevel(), version);
    }

    private Category requireCategory(long id) {
        return repository.findCategory(id).orElseThrow(() -> new InventoryException("Category not found."));
    }

    private String normalizeSku(String input) {
        String sku = input.strip().toUpperCase(Locale.ROOT);
        if (!sku.matches("[A-Z0-9][A-Z0-9_-]{0,23}")) {
            throw new InventoryException("Enter a SKU of 1 to 24 letters, digits, hyphens or underscores, starting with a letter or digit.");
        }
        return sku;
    }

    private String validateText(String input, String label, int maxLength) {
        String text = input.strip();
        if (text.isEmpty() || text.length() > maxLength || text.chars().anyMatch(Character::isISOControl)) {
            throw new InventoryException(label + " must contain 1 to " + maxLength + " printable characters.");
        }
        return text;
    }

    public record ProductDetails(String sku, String name, long categoryId, long unitPriceCents,
                                 int stock, int reorderLevel) {
    }

    public record Dashboard(int productCount, long totalUnits, int lowStock, Map<String, Long> unitsByCategory) {
    }
}
