package com.inventory.controller;

import com.inventory.exception.InventoryException;

import java.io.BufferedReader;
import java.io.Console;
import java.io.EOFException;
import java.io.IOException;
import java.io.PrintWriter;

public final class ConsoleInput {
    private final BufferedReader reader;
    private final PrintWriter output;
    private final Console console;

    public ConsoleInput(BufferedReader reader, PrintWriter output, Console console) {
        this.reader = reader;
        this.output = output;
        this.console = console;
    }

    public String line(String prompt) throws IOException {
        prompt(prompt);
        String value = console == null ? reader.readLine() : console.readLine();
        if (value == null) {
            throw new EOFException();
        }
        return value.strip();
    }

    public char[] password(String prompt) throws IOException {
        prompt(prompt);
        char[] password;
        if (console == null) {
            String value = reader.readLine();
            password = value == null ? null : value.toCharArray();
        } else {
            password = console.readPassword();
        }
        if (password == null) {
            throw new EOFException();
        }
        return password;
    }

    private void prompt(String text) {
        output.print(text);
        output.flush();
    }

    public boolean canHidePasswords() {
        return console != null;
    }

    public long id(String prompt) throws IOException {
        try {
            long value = Long.parseLong(line(prompt));
            if (value >= 0) {
                return value;
            }
        } catch (NumberFormatException ignored) {
            // Report the same validation message as a negative ID.
        }
        throw new InventoryException("Enter a non-negative whole number for the category ID.");
    }

    public int wholeNumber(String value, String label) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            throw new InventoryException(label + " must be a whole number.");
        }
    }

    public String edit(String label, String current) throws IOException {
        String value = line(label + " [" + current + "]: ");
        return value.isEmpty() ? current : value;
    }

    public boolean confirm(String question) throws IOException {
        return line(question + " [y/N]: ").equalsIgnoreCase("y");
    }
}
