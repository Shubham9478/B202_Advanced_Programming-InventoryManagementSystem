package com.inventory.repository;

import com.inventory.model.Category;
import com.inventory.model.Product;
import com.inventory.model.Sale;

import java.util.List;
import java.util.Optional;

public interface InventoryRepository {
    List<Product> findProducts();

    Optional<Product> findProduct(String sku);

    void insertProduct(Product product);

    void updateProduct(Product product);

    void deleteProduct(Product product);

    List<Category> findCategories();

    Optional<Category> findCategory(long id);

    void insertCategory(String name);

    void renameCategory(long id, String name);

    void deleteCategory(long id);

    Sale recordSale(String sku, int quantity, String username);

    List<Sale> findSales();
}
