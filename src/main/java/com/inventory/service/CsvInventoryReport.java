package com.inventory.service;

import com.inventory.model.Product;
import com.inventory.util.Money;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public final class CsvInventoryReport implements InventoryReport {
    @Override
    public Path generate(List<Product> products, Path exportDirectory) throws IOException {
        Files.createDirectories(exportDirectory);
        Path report = Files.createTempFile(exportDirectory, "inventory-", ".csv");
        try (var writer = Files.newBufferedWriter(report)) {
            writer.write("SKU,Name,Category,UnitPriceUSD,Stock,ReorderLevel,LowStock\r\n");
            for (Product product : products) {
                writer.write(String.join(",",
                        cell(product.getSku()),
                        cell(product.getName()),
                        cell(product.getCategory().name()),
                        Money.format(product.getUnitPriceCents()),
                        Integer.toString(product.getStock()),
                        Integer.toString(product.getReorderLevel()),
                        Boolean.toString(product.isLowStock())));
                writer.write("\r\n");
            }
        } catch (IOException exception) {
            try {
                Files.deleteIfExists(report);
            } catch (IOException cleanupFailure) {
                exception.addSuppressed(cleanupFailure);
            }
            throw exception;
        }
        return report.toAbsolutePath();
    }

    private String cell(String value) {
        // Neutralize a text field that spreadsheet software might read as a formula.
        if (!value.isEmpty() && "=+-@".indexOf(value.charAt(0)) >= 0) {
            value = "'" + value;
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}
