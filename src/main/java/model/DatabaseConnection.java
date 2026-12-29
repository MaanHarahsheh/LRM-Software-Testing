package model;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

/** Shared entry point for models that need a connection to MySQL. */
public final class DatabaseConnection {
    // Models call the static method directly. Each call opens its own connection.
    private DatabaseConnection() {}

    /** The caller owns the connection and closes it with try-with-resources. */
    public static Connection getConnection() throws SQLException {
        // A deployed server can supply an external path with -Dlrm.db.config.
        // When running from the project root, the default points to the developer's local settings.
        Path path = Path.of(System.getProperty("lrm.db.config","src/main/resources/database.properties"));
        Properties settings = new Properties();
        // Load the file's key/value pairs. Try-with-resources closes the reader after loading.
        try (Reader reader = Files.newBufferedReader(path)) {
            settings.load(reader);
        } catch (IOException ex) {
            // Report the file path so the caller can diagnose setup errors without logging credentials.
            throw new SQLException("Cannot read database settings at " + path.toAbsolutePath(), ex);
        }

        String url = settings.getProperty("db.url");
        String user = settings.getProperty("db.user");
        String password = settings.getProperty("db.password");
        // Require a MySQL URL, a username and a password entry. An explicitly empty password is accepted.
        if (url == null || !url.startsWith("jdbc:mysql:") || user == null|| user.isBlank() || password == null) {
            throw new SQLException("Configure db.url, db.user and db.password in " + path);
        }
        // Jetty can reload this web app after DriverManager's initial service scan.
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
        } catch (ClassNotFoundException ex) {
            throw new SQLException("MySQL Connector/J is missing from the application.", ex);
        }
        return DriverManager.getConnection(url, user, password);
    }
}
