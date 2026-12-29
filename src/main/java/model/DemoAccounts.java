package model;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Properties;
import java.util.UUID;

/** Optional local demo accounts. Only the command-line setup creates users. */
public final class DemoAccounts {
    private static final Path FILE = Path.of(".env.demo");
    public enum Demo {
        STUDENT("Student"), FACULTY("Faculty Member"), LAB("Laboratory Administrator"), ADMIN(User.SYSTEM_ADMIN);

        public final String role;
        Demo(String role) { this.role = role; }
    }

    private DemoAccounts() {}

    public static boolean enabled() {
        return Files.isRegularFile(FILE);
    }

    private static String email(String name) {
        return "demo." + name + "@example.invalid";
    }

    public static User.Account login(String name) throws IOException, java.sql.SQLException, User.ApprovalRequired {
        Demo demo;
        try {
            demo = Demo.valueOf(name);
        } catch (IllegalArgumentException ex) {
            return null;
        }
        Properties passwords = new Properties();
        try (var reader = Files.newBufferedReader(FILE)) {
            passwords.load(reader);
        }
        User.Account account = User.authenticate(email(name), passwords.getProperty(name));
        return account != null && demo.role.equals(account.role()) ? account : null;
    }

    public static void main(String[] args) throws Exception {
        if (Files.exists(FILE)) throw new IllegalStateException("Demo configuration already exists.");
        try (var connection = DatabaseConnection.getConnection()) {
            String url = connection.getMetaData().getURL().split("[?]")[0];
            if (!url.matches("jdbc:mysql://(localhost|127[.]0[.]0[.]1)(:[0-9]+)?/laboratories")) {
                throw new IllegalStateException("Demo setup requires the local laboratories database.");
            }
            connection.setAutoCommit(false);
            Properties passwords = new Properties();
            String sql = """
                    INSERT INTO users (full_name, email, university_id, password_hash, role, approval_status, department_id)
                    VALUES (?, ?, ?, ?, ?, 'APPROVED', (SELECT MIN(id) FROM departments))
                    """;
            try (var insert = connection.prepareStatement(sql)) {
                for (Demo demo : Demo.values()) {
                    String name = demo.name();
                    String password = UUID.randomUUID().toString();
                    passwords.setProperty(name, password);
                    insert.setString(1, "Demo " + demo.role);
                    insert.setString(2, email(name));
                    insert.setString(3, "DEMO-" + name);
                    insert.setString(4, PasswordHash.create(password.toCharArray()));
                    insert.setString(5, demo.role);
                    insert.executeUpdate();
                }
                try (var writer = Files.newBufferedWriter(FILE, StandardOpenOption.CREATE_NEW)) {
                    passwords.store(writer, "Local demo logins only. Do not share.");
                }
                connection.commit();
            } catch (Exception ex) {
                connection.rollback();
                throw ex;
            }
        }
    }
}
