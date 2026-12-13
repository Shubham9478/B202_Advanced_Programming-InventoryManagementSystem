package com.inventory.controller;

import com.inventory.exception.InventoryException;
import com.inventory.model.Category;
import com.inventory.model.Product;
import com.inventory.model.Sale;
import com.inventory.model.User;
import com.inventory.service.AuthService;
import com.inventory.service.InventoryReport;
import com.inventory.service.InventoryService;
import com.inventory.service.InventoryService.ProductDetails;
import com.inventory.util.Money;

import java.io.EOFException;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Path;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static com.inventory.model.Permission.EXPORT_INVENTORY;
import static com.inventory.model.Permission.MANAGE_INVENTORY;

public final class ConsoleApp {
    private static final DateTimeFormatter SALE_TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")
            .withZone(ZoneOffset.UTC);
    private final ConsoleInput input;
    private final PrintWriter out;
    private final AuthService auth;
    private final InventoryService inventory;
    private final InventoryReport report;
    private final Path reportDirectory;
    private final ExecutorService exports = Executors.newSingleThreadExecutor();
    private Future<Path> pendingReport;

    public ConsoleApp(ConsoleInput input, PrintWriter out, AuthService auth, InventoryService inventory,
                      InventoryReport report, Path reportDirectory) {
        this.input = input;
        this.out = out;
        this.auth = auth;
        this.inventory = inventory;
        this.report = report;
        this.reportDirectory = reportDirectory;
    }

    public void run() throws IOException {
        try (exports) {
            out.println("Inventory and Sales Management System");
            if (!input.canHidePasswords()) {
                out.println("Password masking is available when running in a system terminal.");
            }
            try {
                if (auth.needsSetup()) {
                    setupAccounts();
                }
                loginLoop();
            } catch (EOFException endOfInput) {
                out.println();
            }
            if (pendingReport != null) {
                finishExport();
            }
            out.println("Goodbye.");
        }
    }

    private void setupAccounts() throws IOException {
        out.println("First-run setup. Choose passwords for the admin and staff accounts.");
        char[] adminPassword = newPassword("admin");
        try {
            char[] staffPassword = newPassword("staff");
            try {
                auth.setup(adminPassword, staffPassword);
                out.println("Accounts created.");
            } finally {
                Arrays.fill(staffPassword, '\0');
            }
        } finally {
            Arrays.fill(adminPassword, '\0');
        }
    }

    private char[] newPassword(String username) throws IOException {
        while (true) {
            char[] password = input.password("New password for " + username + ": ");
            boolean confirmed = false;
            try {
                auth.validatePassword(password);
                char[] confirmation = input.password("Confirm password for " + username + ": ");
                try {
                    confirmed = Arrays.equals(password, confirmation);
                } finally {
                    Arrays.fill(confirmation, '\0');
                }
                if (confirmed) {
                    return password;
                }
                out.println("Passwords must match.");
            } catch (InventoryException error) {
                showError(error);
            } finally {
                if (!confirmed) {
                    Arrays.fill(password, '\0');
                }
            }
        }
    }

    private void loginLoop() throws IOException {
        while (true) {
            String username = input.line("\nUsername (Enter to quit): ");
            if (username.isEmpty()) {
                return;
            }
            char[] password = input.password("Password: ");
            User user;
            try {
                user = auth.login(username, password);
            } catch (InventoryException error) {
                showError(error);
                continue;
            } finally {
                Arrays.fill(password, '\0');
            }
            if (session(user)) {
                return;
            }
        }
    }

    private boolean session(User user) throws IOException {
        out.printf("%nSigned in as %s (%s).%n", user.getUsername(), user.getRole());
        while (true) {
            showMenu(user);
            try {
                switch (input.line("Select an option: ")) {
                    case "1" -> dashboard(user);
                    case "2" -> showProducts(inventory.search(user, "", 0));
                    case "3" -> search(user);
                    case "4" -> showProducts(inventory.lowStock(user));
                    case "5" -> recordSale(user);
                    case "6" -> showSales(user);
                    case "7" -> manageProducts(user);
                    case "8" -> categories(user);
                    case "9" -> export(user);
                    case "0" -> { return false; }
                    case "q", "Q" -> { return true; }
                    default -> out.println("Choose an option shown on the menu.");
                }
            } catch (InventoryException error) {
                showError(error);
            }
        }
    }

    private void showMenu(User user) {
        out.print("""

                1  Dashboard
                2  View products
                3  Search and filter products
                4  Low-stock alerts
                5  Record a sale
                6  Sales history
                """);
        if (user.can(MANAGE_INVENTORY)) {
            out.println("7  Manage products");
            out.println("8  Manage categories");
        } else {
            out.println("8  View categories");
        }
        if (user.can(EXPORT_INVENTORY)) {
            out.println("9  Export inventory CSV / check export");
        }
        out.println("0  Log out");
        out.println("Q  Quit");
    }

    private void dashboard(User user) {
        var summary = inventory.dashboard(user);
        out.printf("%nProducts: %d | Units in stock: %d | Low-stock products: %d%n",
                summary.productCount(), summary.totalUnits(), summary.lowStock());
        summary.unitsByCategory().entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(entry -> out.printf("  %s: %d units%n", entry.getKey(), entry.getValue()));
        if (summary.lowStock() > 0) {
            out.println("Open Low-stock alerts to see products at or below their reorder level.");
        }
    }

    private void search(User user) throws IOException {
        String keyword = input.line("SKU or product name contains (Enter for all): ");
        showCategories(inventory.categories(user));
        String category = input.line("Category ID (Enter or 0 for all): ");
        long categoryId = 0;
        if (!category.isEmpty()) {
            try {
                categoryId = Long.parseLong(category);
            } catch (NumberFormatException error) {
                throw new InventoryException("Enter a valid category ID.");
            }
        }
        showProducts(inventory.search(user, keyword, categoryId));
    }

    private void manageProducts(User user) throws IOException {
        user.require(MANAGE_INVENTORY);
        out.println("\n1  Add product");
        out.println("2  Update product");
        out.println("3  Delete product");
        out.println("0  Back");
        switch (input.line("Select an option: ")) {
            case "1" -> {
                List<Category> choices = inventory.categories(user);
                if (choices.isEmpty()) {
                    throw new InventoryException("Create a category before adding products.");
                }
                inventory.addProduct(user, newProduct(choices));
                out.println("Product added.");
            }
            case "2" -> {
                Product current = inventory.product(user, input.line("SKU to update: "));
                out.println("Press Enter on a field to keep its current value.");
                inventory.updateProduct(user, current, editProduct(current, inventory.categories(user)));
                out.println("Product updated.");
            }
            case "3" -> {
                Product current = inventory.product(user, input.line("SKU to delete: "));
                if (input.confirm("Delete " + current.getName() + " (" + current.getSku() + ")?")) {
                    inventory.deleteProduct(user, current);
                    out.println("Product deleted.");
                }
            }
            case "0" -> { }
            default -> out.println("Choose an option shown on the menu.");
        }
    }

    private ProductDetails newProduct(List<Category> choices) throws IOException {
        String sku = input.line("SKU: ");
        String name = input.line("Product name: ");
        showCategories(choices);
        long category = input.id("Category ID: ");
        long price = Money.parseCents(input.line("Unit price (USD): "));
        int stock = input.wholeNumber(input.line("Stock quantity: "), "Stock quantity");
        int reorder = input.wholeNumber(input.line("Reorder level: "), "Reorder level");
        return new ProductDetails(sku, name, category, price, stock, reorder);
    }

    private ProductDetails editProduct(Product current, List<Category> choices) throws IOException {
        String sku = input.edit("SKU", current.getSku());
        String name = input.edit("Product name", current.getName());
        showCategories(choices);
        String category = input.edit("Category ID", Long.toString(current.getCategory().id()));
        long categoryId;
        try {
            categoryId = Long.parseLong(category);
        } catch (NumberFormatException error) {
            throw new InventoryException("Enter a valid category ID.");
        }
        long price = Money.parseCents(input.edit("Unit price (USD)", Money.format(current.getUnitPriceCents())));
        int stock = input.wholeNumber(input.edit("Stock quantity", Integer.toString(current.getStock())),
                "Stock quantity");
        int reorder = input.wholeNumber(input.edit("Reorder level", Integer.toString(current.getReorderLevel())),
                "Reorder level");
        return new ProductDetails(sku, name, categoryId, price, stock, reorder);
    }

    private void categories(User user) throws IOException {
        showCategories(inventory.categories(user));
        if (!user.can(MANAGE_INVENTORY)) {
            return;
        }
        out.println("\n1  Add category");
        out.println("2  Rename category");
        out.println("3  Delete category");
        out.println("0  Back");
        switch (input.line("Select an option: ")) {
            case "1" -> {
                inventory.addCategory(user, input.line("Category name: "));
                out.println("Category added.");
            }
            case "2" -> {
                long id = input.id("Category ID to rename: ");
                inventory.renameCategory(user, id, input.line("New category name: "));
                out.println("Category renamed.");
            }
            case "3" -> {
                long id = input.id("Category ID to delete: ");
                if (input.confirm("Delete category " + id + "?")) {
                    inventory.deleteCategory(user, id);
                    out.println("Category deleted.");
                }
            }
            case "0" -> { }
            default -> out.println("Choose an option shown on the menu.");
        }
    }

    private void recordSale(User user) throws IOException {
        String sku = input.line("SKU to sell: ");
        Product product = inventory.product(user, sku);
        out.printf("%s | USD %s each | %d in stock%n", product.getName(),
                Money.format(product.getUnitPriceCents()), product.getStock());
        int quantity = input.wholeNumber(input.line("Quantity to sell: "), "Quantity");
        Sale sale = inventory.recordSale(user, sku, quantity);
        out.printf("Sale #%d recorded. Total: USD %s.%n", sale.id(), Money.format(sale.totalCents()));
    }

    private void showCategories(List<Category> categories) {
        if (categories.isEmpty()) {
            out.println("No categories yet.");
            return;
        }
        out.println("Categories");
        categories.forEach(category -> out.printf("  %d  %s%n", category.id(), category.name()));
    }

    private void showProducts(List<Product> products) {
        if (products.isEmpty()) {
            out.println("No matching products.");
            return;
        }
        out.println();
        out.printf("%-24s %-30s %-20s %12s %9s %9s  %s%n",
                "SKU", "Product", "Category", "Price (USD)", "Stock", "Reorder", "Status");
        for (Product product : products) {
            out.printf("%-24s %-30s %-20s %12s %9d %9d  %s%n", product.getSku(),
                    shorten(product.getName(), 30), shorten(product.getCategory().name(), 20),
                    Money.format(product.getUnitPriceCents()), product.getStock(), product.getReorderLevel(),
                    product.isLowStock() ? "LOW" : "OK");
        }
    }

    private void showSales(User user) {
        List<Sale> sales = inventory.sales(user);
        if (sales.isEmpty()) {
            out.println("No sales recorded.");
            return;
        }
        out.println();
        out.printf("%-6s %-19s %-24s %-26s %9s %12s %16s  %s%n",
                "ID", "Time (UTC)", "SKU", "Product", "Quantity", "Unit (USD)", "Total (USD)", "Sold by");
        for (Sale sale : sales) {
            out.printf("%-6d %-19s %-24s %-26s %9d %12s %16s  %s%n", sale.id(),
                    SALE_TIME.format(sale.soldAt()), sale.sku(), shorten(sale.productName(), 26), sale.quantity(),
                    Money.format(sale.unitPriceCents()), Money.format(sale.totalCents()), sale.soldBy());
        }
    }

    private String shorten(String text, int limit) {
        int codePoints = text.codePointCount(0, text.length());
        if (codePoints <= limit) {
            return text;
        }
        return text.substring(0, text.offsetByCodePoints(0, limit - 3)) + "...";
    }

    private void export(User user) {
        user.require(EXPORT_INVENTORY);
        if (pendingReport == null) {
            pendingReport = exports.submit(() -> report.generate(inventory.exportProducts(user), reportDirectory));
            out.println("Export started in the background. Select option 9 again to check it.");
        } else if (pendingReport.isDone()) {
            finishExport();
        } else {
            out.println("Export is still running.");
        }
    }

    private void finishExport() {
        try {
            out.println("Inventory CSV saved to " + pendingReport.get());
        } catch (ExecutionException error) {
            out.println("Export failed. " + error.getCause().getMessage());
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            out.println("Export wait interrupted.");
        } finally {
            pendingReport = null;
        }
    }

    private void showError(InventoryException error) {
        out.println("Error: " + error.getMessage());
    }
}
