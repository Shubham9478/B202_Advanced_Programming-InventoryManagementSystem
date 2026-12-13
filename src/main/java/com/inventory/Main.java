package com.inventory;

import com.inventory.controller.ConsoleApp;
import com.inventory.controller.ConsoleInput;
import com.inventory.database.Database;
import com.inventory.exception.InventoryException;
import com.inventory.repository.SQLiteInventoryRepository;
import com.inventory.repository.UserRepository;
import com.inventory.service.AuthService;
import com.inventory.service.CsvInventoryReport;
import com.inventory.service.InventoryService;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.sql.SQLException;

public final class Main {
    private Main() {
    }

    public static void main(String[] args) {
        if (args.length == 1 && args[0].equals("--help")) {
            System.out.println("Usage: java -jar inventory-management-system-1.0.0-app.jar [--data-dir <directory>]");
            return;
        }
        if (args.length != 0 && (args.length != 2 || !args[0].equals("--data-dir") || args[1].isBlank())) {
            System.err.println("Invalid arguments. Run with --help for usage.");
            System.exit(2);
        }

        try {
            Path dataDirectory = Path.of(args.length == 0 ? "database" : args[1]);
            Database database = new Database(dataDirectory.resolve("inventory.db"));
            database.initialize();

            PrintWriter output = new PrintWriter(System.out, true);
            ConsoleInput input = new ConsoleInput(new BufferedReader(new InputStreamReader(System.in)),
                    output, System.console());
            ConsoleApp app = new ConsoleApp(input, output, new AuthService(new UserRepository(database)),
                    new InventoryService(new SQLiteInventoryRepository(database)), new CsvInventoryReport(),
                    dataDirectory.resolve("reports"));
            app.run();
        } catch (InventoryException | IOException | SQLException | InvalidPathException error) {
            System.err.println("Application error: " + error.getMessage());
            System.exit(1);
        }
    }
}
