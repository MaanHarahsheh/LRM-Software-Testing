package model;

import DTO.UserDTO;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

public final class User {
    // Example: maan.h@student.uni.edu. Java joins the quoted pieces with +.
    // In the regex, [...] matches one listed character and (?:...) groups parts without saving a capture.
    private static final Pattern EMAIL = Pattern.compile(
            "[A-Za-z0-9_+%-]+"       // One or more letters (A-Z, a-z), digits (0-9), or literal _ + % -.
            + "(?:\\."              // Start a group with a literal dot. Java turns \\ into one regex backslash.
            + "[A-Za-z0-9_+%-]+"    // Require at least one allowed character after the dot.
            + ")*"                  // Repeat the dot-and-text group zero or more times, as in maan.h.
            + "@"                   // Separate the local part from the domain.
            + "[A-Za-z0-9]"         // Start the first domain label (student) with a letter or digit.
            + "(?:[A-Za-z0-9-]*"    // Allow zero or more letters, digits or hyphens in the middle.
            + "[A-Za-z0-9])?"       // End with a letter or digit. The optional group (?) allows a one-letter label.
            + "(?:\\."              // Start each additional domain label with a literal dot.
            + "[A-Za-z0-9]"         // Require a letter or digit immediately after the dot.
            + "(?:[A-Za-z0-9-]*"    // Hyphens are allowed inside this label too.
            + "[A-Za-z0-9])?"       // The optional remainder must end with a letter or digit.
            + ")+"                  // Require one or more additional labels, such as .uni.edu.
    );

    private User() {}

    public static final String SYSTEM_ADMIN = "System Administrator";
    public static final List<String> ROLES = List.of("Student", "Faculty Member", "Laboratory Administrator", SYSTEM_ADMIN);

    public record Account(long id, String role, long version) {}

    public static final List<String> ACCOUNT_TYPES = List.of("Student", "Faculty Member", "Laboratory Administrator");

    public record DirectoryEntry(long id, String name, String email, String universityId, String faculty,
                                 String department, String role, boolean blocked, String requestedRole,
                                 String approvalStatus) {}

    public static final class ApprovalRequired extends Exception {
        private ApprovalRequired(String status) {
            super("DECLINED".equals(status) ? "Your registration was declined. Contact your system administrator."
                    : "Your registration is awaiting System Administrator approval.");
        }
    }

    public static Account authenticate(String email, String password) throws SQLException, ApprovalRequired {

        if (email.isBlank() || email.length() > 254 || password == null|| password.isEmpty() || password.length() > 128) {
            return null;
        }

        Account account = null;
        String hash = null;
        String approval = null;
        String sql = "SELECT id, role, session_version, password_hash, approval_status FROM users WHERE email = ? AND blocked = FALSE";
        try (var connection = DatabaseConnection.getConnection();
             var statement = connection.prepareStatement(sql)) {
            statement.setString(1, email);
            try (var row = statement.executeQuery()) {
                if (row.next()) {
                    account = new Account(row.getLong("id"), row.getString("role"), row.getLong("session_version"));
                    hash = row.getString("password_hash");
                    approval = row.getString("approval_status");
                }
            }
        }
        // Do comparable password work for unknown addresses, after releasing the connection.
        if (account == null) {
            PasswordHash.create(password.toCharArray());//this is so the attecert don't hava a exact time differnt btween exising emaill and nonexisting email 
            return null;
        }
        if (!PasswordHash.verify(password.toCharArray(), hash)) return null;
        if (!"APPROVED".equals(approval)) throw new ApprovalRequired(approval);
        return ROLES.contains(account.role()) ? account : null;
    }

    public static boolean isCurrent(Account account) throws SQLException {
        String sql = "SELECT role FROM users WHERE id = ? AND session_version = ? AND blocked = FALSE AND approval_status='APPROVED'";
        try (var connection = DatabaseConnection.getConnection();
             var statement = connection.prepareStatement(sql)) {
            statement.setLong(1, account.id());
            statement.setLong(2, account.version());
            try (var row = statement.executeQuery()) {
                return row.next() && account.role().equals(row.getString("role"));
            }
        }
    }

    public static UserDTO profile(long id) throws SQLException {
        String sql = """
                SELECT u.full_name, u.email, u.university_id, d.faculty_id, u.department_id
                FROM users u JOIN departments d ON d.id = u.department_id
                WHERE u.id = ? AND u.blocked = FALSE
                """;
        try (var connection = DatabaseConnection.getConnection();
             var statement = connection.prepareStatement(sql)) {
            statement.setLong(1, id);
            try (var row = statement.executeQuery()) {
                if (!row.next()) {
                    return null;
                }
                return new UserDTO(row.getString("full_name"), row.getString("email"), row.getString("university_id"), row.getLong("faculty_id"), row.getLong("department_id"));
            }
        }
    }

    public static List<DirectoryEntry> listUsers() throws SQLException {
        String sql = """
                SELECT u.id, u.full_name, u.email, u.university_id, f.name AS faculty, d.name AS department,
                       u.role, u.blocked, u.requested_role, u.approval_status
                FROM users u JOIN departments d ON d.id = u.department_id
                JOIN faculties f ON f.id = d.faculty_id
                ORDER BY (u.approval_status='PENDING') DESC, u.full_name, u.id
                """;
        List<DirectoryEntry> users = new ArrayList<>();
        try (var connection = DatabaseConnection.getConnection();
             var statement = connection.prepareStatement(sql);
             var rows = statement.executeQuery()) {
            while (rows.next()) {
                users.add(new DirectoryEntry(rows.getLong("id"), rows.getString("full_name"),
                        rows.getString("email"), rows.getString("university_id"), rows.getString("faculty"),
                        rows.getString("department"), rows.getString("role"), rows.getBoolean("blocked"),
                        rows.getString("requested_role"), rows.getString("approval_status")));
            }
        }
        return users;
    }

    public static boolean manage(Account actor, long targetId, String action, String role) throws SQLException {
        if (!SYSTEM_ADMIN.equals(actor.role()) || targetId <= 0 || actor.id() == targetId) {
            throw new IllegalArgumentException("Choose another user to manage.");
        }
        // Check the administrator and target in the same SQL statement as the change.
        String update = switch (action) {
            case "block" -> "SET u.blocked = TRUE, u.session_version = u.session_version + 1";
            case "unblock" -> "SET u.blocked = FALSE";
            case "role" -> {
                if (!ROLES.contains(role)) {
                    throw new IllegalArgumentException("Choose a valid role.");
                }
                yield "SET u.role = ?, u.requested_role = NULL, u.session_version = u.session_version + 1";
            }
            case "approve" -> "SET u.role = u.requested_role, u.requested_role = NULL, "
                    + "u.approval_status='APPROVED', u.session_version = u.session_version + 1";
            case "decline" -> "SET u.approval_status='DECLINED', u.session_version = u.session_version + 1";
            case "delete" -> "";
            default -> throw new IllegalArgumentException("Unknown account action.");
        };
        String command = action.equals("delete") ? "DELETE u FROM users u" : "UPDATE users u";
        String sql = command + " JOIN users a ON a.id = ? " + update
                + " WHERE u.id = ? AND a.blocked = FALSE AND a.role = ? AND a.session_version = ?"
                + " AND a.approval_status='APPROVED'";
        if ("approve".equals(action) || "decline".equals(action)) {
            sql += " AND u.approval_status='PENDING' AND u.requested_role IN ('Student','Faculty Member','Laboratory Administrator')";
        } else if (!"delete".equals(action)) {
            sql += " AND u.approval_status='APPROVED'";
        }
        try (var connection = DatabaseConnection.getConnection();
             var statement = connection.prepareStatement(sql)) {
            int index = 1;
            statement.setLong(index++, actor.id());
            if (action.equals("role")) {
                statement.setString(index++, role);
            }
            statement.setLong(index++, targetId);
            statement.setString(index++, SYSTEM_ADMIN);
            statement.setLong(index, actor.version());
            return statement.executeUpdate() == 1;
        }
    }

    // Group department choices by faculty so the form can show their relationship.
    public record Choices(Map<Long, String> faculties, Map<Long, Map<Long, String>> departments) {}

    public static Choices registrationChoices() throws SQLException {

        Map<Long, String> faculties = new LinkedHashMap<>();
        Map<Long, Map<Long, String>> departments = new LinkedHashMap<>();

        String sql = """
                SELECT f.id, f.name, d.id, d.name
                FROM faculties f JOIN departments d ON d.faculty_id = f.id
                ORDER BY f.name, d.name
                """;
        try (var connection = DatabaseConnection.getConnection();
             var statement = connection.prepareStatement(sql);
             var rows = statement.executeQuery()) {
            while (rows.next()) {
                long facultyId = rows.getLong(1);
                faculties.put(facultyId, rows.getString(2));
                departments.computeIfAbsent(facultyId, key -> new LinkedHashMap<>()).put(rows.getLong(3), rows.getString(4));
            }
        }
        return new Choices(faculties, departments);
    }

    public enum Result { CREATED, UPDATED, DUPLICATE, INVALID_DEPARTMENT }

    private static void validateProfile(UserDTO user) {
        if (user.fullName().isBlank() || user.fullName().length() > 150|| user.universityId().isBlank() || user.universityId().length() > 64) {
            throw new IllegalArgumentException("Enter your full name and university ID.");
        }
        if (user.email().length() > 254 || !EMAIL.matcher(user.email()).matches()) {
            throw new IllegalArgumentException("Enter a valid university email address.");
        }
    }

    public static Result updateProfile(Account actor, UserDTO user) throws SQLException {
        validateProfile(user);
        // Only the session identifies the account. Role and block status are never profile fields.
        String sql = """
                UPDATE users u JOIN departments d ON d.id = ? AND d.faculty_id = ?
                SET u.full_name = ?, u.email = ?, u.university_id = ?, u.department_id = d.id
                WHERE u.id = ? AND u.blocked = FALSE AND u.session_version = ?
                """;
        try (var connection = DatabaseConnection.getConnection();
             var statement = connection.prepareStatement(sql)) {
            statement.setLong(1, user.departmentId());
            statement.setLong(2, user.facultyId());
            statement.setString(3, user.fullName());
            statement.setString(4, user.email());
            statement.setString(5, user.universityId());
            statement.setLong(6, actor.id());
            statement.setLong(7, actor.version());
            return statement.executeUpdate() == 1 ? Result.UPDATED : Result.INVALID_DEPARTMENT;
        } catch (SQLException ex) {
            if (ex.getErrorCode() == 1062) {
                return Result.DUPLICATE;
            }
            throw ex;
        }
    }

    public static Result register(UserDTO user, String password, String accountType) throws SQLException {
        validateProfile(user);
        if (accountType == null || !ACCOUNT_TYPES.contains(accountType)) {
            throw new IllegalArgumentException("Choose a valid account type.");
        }
        if (password == null || password.isBlank() || password.length() < 15 || password.length() > 128) {
            throw new IllegalArgumentException("Use a password of 15 to 128 characters.");
        }
        if (user.facultyId() <= 0 || user.departmentId() <= 0) {
            return Result.INVALID_DEPARTMENT;
        }

        // Check the submitted pair in the same statement that creates the user.
        String sql = """
                INSERT INTO users (full_name, email, university_id, password_hash, requested_role, department_id, approval_status)
                SELECT ?, ?, ?, ?, ?, id, 'PENDING' FROM departments WHERE id = ? AND faculty_id = ?
                """;
        String hash = PasswordHash.create(password.toCharArray());
        try (var connection = DatabaseConnection.getConnection();
             var statement = connection.prepareStatement(sql)) {
            statement.setString(1, user.fullName());
            statement.setString(2, user.email());
            statement.setString(3, user.universityId());
            statement.setString(4, hash);
            // Resource management still requires a separate department assignment.
            statement.setString(5, accountType);
            statement.setLong(6, user.departmentId());
            statement.setLong(7, user.facultyId());
            return statement.executeUpdate() == 1 ? Result.CREATED : Result.INVALID_DEPARTMENT;
        } catch (SQLException ex) {
            // MySQL returns 1062 when a unique key already exists.
            if (ex.getErrorCode() == 1062) {
                return Result.DUPLICATE;
            }
            throw ex;
        }
    }
}
