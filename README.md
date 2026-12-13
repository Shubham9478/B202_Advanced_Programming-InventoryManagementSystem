# Inventory and Sales Management System

A Java console application for a small shop. Administrators manage the stock catalogue and export reports. Staff can look up products, record sales and check stock levels. The application saves its data in a local SQLite file.

## Run the application

Use JDK 21 or newer and Maven 3.9+. From the project root, run:

```sh
mvn clean verify
java --enable-native-access=ALL-UNNAMED -jar target/inventory-management-system-1.0.0-app.jar
```

The `-app.jar` includes SQLite JDBC. The first launch asks you to set and confirm passwords for `admin` and `staff`. Use 8–128 characters per password. Log in with one of those accounts. A normal terminal masks password entry.

In IntelliJ IDEA, open `pom.xml` as a Maven project, select a JDK version of 21 or higher, and choose **Inventory Management System** from the run configuration list. This configuration enables the native access SQLite needs. IntelliJ's Run console may show typed passwords. Use the JAR command above in a terminal if you want to mask them.

The default database is `database/inventory.db`. To rehearse with an isolated database, use:

```sh
java --enable-native-access=ALL-UNNAMED -jar target/inventory-management-system-1.0.0-app.jar --data-dir database/demo
```

## Use the console

| Task | Admin | Staff |
| --- | :---: | :---: |
| View dashboard, products and categories | ✓ | ✓ |
| Search by SKU or product name and filter by category | ✓ | ✓ |
| Record sales, view sales history and see low-stock alerts | ✓ | ✓ |
| Add, edit or delete products | ✓ | |
| Add, rename or delete empty categories | ✓ | |
| Export inventory to CSV | ✓ | |

1. Sign in as `admin`. Open **8 → 1** to add a category, then **7 → 1** to add a product. Prices are in USD. Give the product a unique SKU, a starting stock quantity and a reorder level.
2. Use **3** to search by part of a name or SKU. Enter a category ID to narrow the results or press Enter to search all categories.
3. Use **5** to sell a quantity. A successful sale immediately reduces stock and is listed under **6**. Open **4** for products with stock at or below their reorder level.
4. As admin, use **9** to start a CSV export in the background. Select **9** again to check it. The console prints the path when the file is ready. Exports are stored in the data directory's `reports` subfolder.
5. Use **0** to switch accounts and **Q** to quit. The application finishes any outstanding export on exit.

Deleting a product removes it from the catalogue. Previous sales retain their original SKU, product name, price and seller. Move or remove products from a category before deleting it.

## Architecture

```mermaid
flowchart TD
    A[Administrator or Staff] --> B[Console input and menus]
    B --> C[Authentication and inventory services]
    C --> D[Repository interfaces and JDBC implementation]
    D --> E[(Local SQLite database)]
    C --> F[CSV report writer]
```

| Concept | Where to find it |
| --- | --- |
| Classes and encapsulation | `Product` holds private fields with read accessors. Updates are validated as a replacement product, carrying the stored version. |
| Inheritance, abstraction and polymorphism | `Admin` and `Staff` extend the abstract `User` class. Code calls `User.can()` and Java dispatches to the role's implementation. |
| Interfaces | `InventoryRepository` defines persistence operations. `InventoryReport` defines report generation. |
| Collections | JDBC query results are accumulated in an `ArrayList`. The dashboard aggregates stock per category with a `HashMap`. |
| Exceptions and input/output | The console reports invalid input and database errors. The CSV writer exports inventory to a UTF-8 file. |
| JDBC and transactions | The sale and its stock deduction commit together. A version check protects against saving an older product edit over a sale. |
| Concurrency | A single worker thread generates reports while the menu stays available. |

## Verification

Run `mvn test` for the JUnit integration tests. Each test uses a temporary SQLite database.
