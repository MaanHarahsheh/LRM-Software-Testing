/*
 * Maan - R01-R05
 * Provides temporary MySQL accounts for the user management tests.
 * Creates users with selected roles and account states, checks stored
 * registration data and removes the fixture's own records on close.
 */
package model;

import DTO.UserDTO;
import java.io.BufferedReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.*;
import java.util.Properties;
import java.util.UUID;
import org.junit.Assume;
import static org.junit.Assert.*;

/** Test-only MySQL fixture in model so it can use the package-private password encoder. */
public final class TestAccounts implements AutoCloseable {
    public static final String PASSWORD = "synthetic-test-password";
    private static final String OWNED = " WHERE email LIKE ? OR university_id LIKE ?";
    private final Connection connection;
    private final String prefix = "test" + UUID.randomUUID().toString().replace("-", "");
    public final String email = prefix + "@example.test";
    public final String universityId = prefix + "-id";

    public TestAccounts() throws Exception {
        Assume.assumeTrue("Use the isolated test runner", Boolean.getBoolean("lrm.integration"));
        String config = System.getProperty("lrm.db.config");
        assertNotNull("Explicit disposable database configuration required", config);
        Properties settings = new Properties();
        try (BufferedReader input = Files.newBufferedReader(Path.of(config))) {
            settings.load(input);
        }
        assertTrue("Use a loopback lrm_test instance only",
                settings.getProperty("db.url", "").matches("jdbc:mysql://127[.]0[.]0[.]1:[0-9]+/lrm_test"));
        connection = DatabaseConnection.getConnection();
    }

    public String emailOfLength(int length) {
        // Keep the prefix first so count() and close() find long addresses too.
        return prefix + "x".repeat(length - email.length()) + "@example.test";
    }

    public UserDTO profile() {
        return new UserDTO("Test user", email, universityId, 1, 1);
    }

    public User.Account student() throws SQLException {
        return loginFixture(email, PASSWORD);
    }

    public User.Account seed(String role, String state, boolean blocked) throws SQLException {
        return insert(email, universityId, role, state, blocked, PasswordHash.create(PASSWORD.toCharArray()));
    }

    public User.Account otherStudent() throws SQLException {
        return insert(prefix + "other@example.test", prefix + "-other", "Student", "APPROVED", false, "unused");
    }

    public User.Account loginFixture(String address, String password) throws SQLException {
        return insert(address, universityId, "Student", "APPROVED", false,
                PasswordHash.create(password.toCharArray()));
    }

    private User.Account insert(String address, String universityId, String role, String state,
                                boolean blocked, String hash) throws SQLException {
        String sql = """
                INSERT INTO users(full_name,email,university_id,department_id,password_hash,
                                  role,approval_status,blocked,session_version)
                VALUES('Test user',?,?,1,?,?,?,?,7)
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, address);
            statement.setString(2, universityId);
            statement.setString(3, hash);
            statement.setString(4, role);
            statement.setString(5, state);
            statement.setBoolean(6, blocked);
            assertEquals(1, statement.executeUpdate());
            try (ResultSet keys = statement.getGeneratedKeys()) {
                assertTrue(keys.next());
                return new User.Account(keys.getLong(1), role, 7L);
            }
        }
    }

    public int count() throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT COUNT(*) FROM users" + OWNED)) {
            statement.setString(1, prefix + "%");
            statement.setString(2, prefix + "%");
            try (ResultSet result = statement.executeQuery()) {
                assertTrue(result.next());
                return result.getInt(1);
            }
        }
    }

    public void assertRegistration(String address, String password, String requested,
                                   String fullName, String universityId) throws SQLException {
        String sql = "SELECT email, full_name, university_id, password_hash, approval_status, requested_role, department_id "
                + "FROM users WHERE email=?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, address);
            try (ResultSet row = statement.executeQuery()) {
                assertTrue(row.next());
                assertEquals(address, row.getString("email"));
                assertEquals(fullName, row.getString("full_name"));
                assertEquals(universityId, row.getString("university_id"));
                assertEquals(1L, row.getLong("department_id"));
                assertEquals("PENDING", row.getString("approval_status"));
                assertEquals(requested, row.getString("requested_role"));
                String stored = row.getString("password_hash");
                assertNotEquals(password, stored);
                assertTrue(PasswordHash.verify(password.toCharArray(), stored));
                assertFalse(row.next());
            }
        }
    }

    @Override
    public void close() throws SQLException {
        // The application opens independent connections. A rollback here would miss their commits.
        try (connection; PreparedStatement statement = connection.prepareStatement("DELETE FROM users" + OWNED)) {
            statement.setString(1, prefix + "%");
            statement.setString(2, prefix + "%");
            statement.executeUpdate();
            assertEquals(0, count());
        }
    }
}
