package com.inventory.service;

import com.inventory.model.Product;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

public interface InventoryReport {
    Path generate(List<Product> products, Path exportDirectory) throws IOException;
}
