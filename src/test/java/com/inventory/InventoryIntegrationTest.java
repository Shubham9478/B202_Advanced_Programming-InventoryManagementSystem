package com.inventory;

import com.inventory.database.Database;
import com.inventory.exception.InventoryException;
import com.inventory.model.Admin;
import com.inventory.model.Staff;
import com.inventory.model.User;
import com.inventory.repository.SQLiteInventoryRepository;
import com.inventory.repository.UserRepository;
import com.inventory.service.AuthService;
import com.inventory.service.CsvInventoryReport;
import com.inventory.service.InventoryService;
import com.inventory.service.InventoryService.ProductDetails;
import com.inventory.util.Money;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class InventoryIntegrationTest {
    @TempDir
    Path directory;

    private final User admin = new Admin("admin");
    private final User staff = new Staff("staff");
    private Database database;
    private InventoryService inventory;
    private long category;

    @BeforeEach
    void initializeDatabase() throws Exception {
        database = new Database(directory.resolve("inventory.db"));
        database.initialize();
        inventory = new InventoryService(new SQLiteInventoryRepository(database));
        inventory.addCategory(admin, "Stationery");
        category = inventory.categories(admin).getFirst().id();
    }

    @Test
    void firstRunStoresDistinctHashesAndAuthenticatesBothRoles() throws Exception {
        UserRepository users = new UserRepository(database);
        AuthService auth = new AuthService(users);
        char[] password = "Example-pass-1".toCharArray();

        assertTrue(auth.needsSetup());
        assertThrows(InventoryException.class, () -> auth.setup("short".toCharArray(), password));
        assertTrue(auth.needsSetup());
        auth.setup(password, password);
        database.initialize();
        assertFalse(auth.needsSetup());

        String adminHash = users.find("admin").orElseThrow().passwordHash();
        String staffHash = users.find("staff").orElseThrow().passwordHash();
        assertNotEquals(adminHash, staffHash);
        assertFalse(adminHash.contains(new String(password)));
        assertInstanceOf(Admin.class, auth.login("ADMIN", password));
        assertInstanceOf(Staff.class, auth.login("staff", password));
        assertThrows(InventoryException.class, () -> auth.login("staff", "Incorrect-password".toCharArray()));
    }

    @Test
    void staffCanViewInventoryButCannotManageItOrExport() {
        addNotebook();
        var product = inventory.product(staff, "NB-101");

        assertEquals(1, inventory.dashboard(staff).productCount());
        assertEquals(1, inventory.categories(staff).size());
        assertThrows(InventoryException.class, () -> inventory.addCategory(staff, "Other"));
        assertThrows(InventoryException.class, () -> inventory.deleteProduct(staff, product));
        assertThrows(InventoryException.class, () -> inventory.exportProducts(staff));
    }

    @Test
    void productsSupportSearchUpdateAndDeleteWithUniqueSkus() {
        addNotebook();
        inventory.addCategory(admin, "Accessories");
        long accessories = inventory.categories(admin).getFirst().id();
        assertEquals(1, inventory.search(admin, "NOTE", category).size());
        assertTrue(inventory.search(admin, "note", accessories).isEmpty());
        assertThrows(InventoryException.class, this::addNotebook);
        assertThrows(InventoryException.class, () -> Money.parseCents("4.999"));

        var original = inventory.product(admin, "nb-101");
        inventory.updateProduct(admin, original, new ProductDetails("NB-102", "Desk Notebook", accessories,
                Money.parseCents("4.50"), 10, 1));
        assertTrue(inventory.search(admin, "NB-101", 0).isEmpty());
        var updated = inventory.product(admin, "NB-102");
        assertEquals("Desk Notebook", updated.getName());
        assertEquals(450, updated.getUnitPriceCents());
        assertEquals("Accessories", updated.getCategory().name());

        inventory.deleteProduct(admin, updated);
        assertEquals(0, inventory.dashboard(admin).productCount());
    }

    @Test
    void categoriesCanBeRenamedAndEmptyCategoriesCanBeDeleted() {
        addNotebook();
        inventory.renameCategory(admin, category, "Office Supplies");
        assertEquals("Office Supplies", inventory.product(admin, "NB-101").getCategory().name());
        assertThrows(InventoryException.class, () -> inventory.addCategory(admin, "office supplies"));
        assertThrows(InventoryException.class, () -> inventory.deleteCategory(admin, category));
        inventory.deleteProduct(admin, inventory.product(admin, "NB-101"));
        inventory.deleteCategory(admin, category);
        assertTrue(inventory.categories(admin).isEmpty());
    }

    @Test
    void saleReducesStockAndKeepsHistoricalDetailsAfterProductDeletion() {
        seedUsers();
        addNotebook();

        var sale = inventory.recordSale(staff, "nb-101", 3);
        assertEquals(1275, sale.totalCents());
        assertEquals("staff", sale.soldBy());
        assertEquals(2, inventory.product(admin, "NB-101").getStock());
        assertEquals(1, inventory.lowStock(admin).size());
        assertEquals(2L, inventory.dashboard(admin).unitsByCategory().get("Stationery"));

        var product = inventory.product(admin, "NB-101");
        inventory.updateProduct(admin, product, new ProductDetails("NB-101", "Renamed", category, 500, 2, 2));
        inventory.deleteProduct(admin, inventory.product(admin, "NB-101"));
        var reopened = new InventoryService(new SQLiteInventoryRepository(
                new Database(directory.resolve("inventory.db"))));
        assertEquals(sale, reopened.sales(admin).getFirst());
        assertEquals("Notebook", reopened.sales(admin).getFirst().productName());
    }

    @Test
    void insufficientStockAndFailedSaleInsertBothPreserveStock() throws Exception {
        seedUsers();
        addNotebook();

        assertThrows(InventoryException.class, () -> inventory.recordSale(staff, "NB-101", 6));
        assertThrows(InventoryException.class, () -> inventory.recordSale(staff, "NB-101", 0));
        try (var connection = database.open(); var statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TRIGGER reject_sale BEFORE INSERT ON sales
                    BEGIN SELECT RAISE(ABORT, 'test failure'); END
                    """);
        }
        assertThrows(InventoryException.class, () -> inventory.recordSale(staff, "NB-101", 1));
        assertEquals(5, inventory.product(admin, "NB-101").getStock());
        assertTrue(inventory.sales(admin).isEmpty());
    }

    @Test
    void concurrentSalesCannotOversellOrBeOverwrittenByAnOlderEdit() throws Exception {
        seedUsers();
        addNotebook();
        var original = inventory.product(admin, "NB-101");
        var start = new CountDownLatch(1);

        try (var tasks = Executors.newFixedThreadPool(2)) {
            var first = tasks.submit(() -> trySale(start));
            var second = tasks.submit(() -> trySale(start));
            start.countDown();
            assertNotEquals(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));
        }

        var edit = new ProductDetails("NB-101", "Changed", category, 425, 5, 2);
        assertThrows(InventoryException.class, () -> inventory.updateProduct(admin, original, edit));
        assertEquals(1, inventory.sales(admin).size());
        assertEquals(1, inventory.product(admin, "NB-101").getStock());
    }

    @Test
    void reportEscapesQuotesAndCommasAndKeepsMoneyAtTwoDecimals() throws Exception {
        inventory.addProduct(admin, new ProductDetails("PEN-1", "=Blue, \"fine tip\"", category, 250, 0, 1));
        var products = inventory.exportProducts(admin);
        Path report = new CsvInventoryReport().generate(products, directory.resolve("reports"));

        assertEquals("""
                SKU,Name,Category,UnitPriceUSD,Stock,ReorderLevel,LowStock
                "PEN-1","'=Blue, ""fine tip""\","Stationery",2.50,0,1,true
                """, Files.readString(report).replace("\r\n", "\n"));
    }

    private void seedUsers() {
        new UserRepository(database).createInitialAccounts("unused-in-this-test", "unused-in-this-test");
    }

    private void addNotebook() {
        inventory.addProduct(admin, new ProductDetails("NB-101", "Notebook", category, 425, 5, 2));
    }

    private boolean trySale(CountDownLatch start) throws InterruptedException {
        start.await();
        try {
            inventory.recordSale(staff, "NB-101", 4);
            return true;
        } catch (InventoryException error) {
            assertTrue(error.getMessage().startsWith("Insufficient stock"), error.getMessage());
            return false;
        }
    }
}
