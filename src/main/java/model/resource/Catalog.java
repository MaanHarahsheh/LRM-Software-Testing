package model.resource;

import static model.resource.factory.ResourceFactory.*;
import java.sql.*;
import java.util.*;
import model.User;
import model.User.Account;

public final class Catalog {
    private final Connection db;
    private final Account user;
    public static final String LAB_ADMIN = "Laboratory Administrator";

    public Catalog(Connection db, Account user) {
        this.db = db;
        this.user = user;
    }

    public boolean system() {
        return User.SYSTEM_ADMIN.equals(user.role());
    }

    public boolean manager() {
        return system() || LAB_ADMIN.equals(user.role());
    }

    private static void require(boolean allowed) {
        if (!allowed) throw new SecurityException();
    }

    private static void bind(PreparedStatement statement, Object... args) throws SQLException {
        for (int i = 0; i < args.length; i++) statement.setObject(i + 1, args[i]);
    }

    void update(String sql, Object... args) throws SQLException {
        try (var statement = db.prepareStatement(sql)) {
            bind(statement, args);
            statement.executeUpdate();
        }
    }

    List<Map<String,String>> query(String sql, Object... args) throws SQLException {
        List<Map<String,String>> rows = new ArrayList<>();
        try (var statement = db.prepareStatement(sql)) {
            bind(statement, args);
            try (var result = statement.executeQuery()) {
                var meta = result.getMetaData();
                while (result.next()) {
                    Map<String,String> row = new HashMap<>();
                    for (int i = 1; i <= meta.getColumnCount(); i++) {
                        row.put(meta.getColumnLabel(i), Objects.toString(result.getString(i), ""));
                    }
                    rows.add(row);
                }
            }
        }
        return rows;
    }

    // Match the verified session again. All reads, including images, use the same scope.
    public String scope() {
        String rule = system() ? "TRUE" : manager()
                ? "EXISTS (SELECT 1 FROM resource_admins a WHERE a.user_id=u.id AND a.department_id=d.id)"
                : "u.department_id=d.id";
        return " EXISTS (SELECT 1 FROM users u WHERE u.id=? AND u.role=? AND u.session_version=?"
                + " AND NOT u.blocked AND " + rule + ")";
    }

    public List<Map<String,String>> departments() throws SQLException {
        return query("SELECT d.id, CONCAT(f.name,' / ',d.name) AS name FROM departments d"
                + " JOIN faculties f ON f.id=d.faculty_id WHERE " + scope() + " ORDER BY f.name,d.name",
                user.id(), user.role(), user.version());
    }

    public List<Map<String,String>> categories() throws SQLException {
        return query("SELECT id,name FROM resource_categories ORDER BY name");
    }

    public List<Map<String,String>> admins() throws SQLException {
        require(system());
        return query("SELECT id, CONCAT(full_name,' (',email,')') AS name FROM users"
                + " WHERE role=? AND NOT blocked ORDER BY full_name", LAB_ADMIN);
    }

    public List<Map<String,String>> assignments() throws SQLException {
        require(system());
        return query("""
                SELECT a.*, u.email, CONCAT(f.name,' / ',d.name) AS department
                FROM resource_admins a JOIN users u ON a.user_id=u.id
                JOIN departments d ON a.department_id=d.id JOIN faculties f ON d.faculty_id=f.id
                ORDER BY u.email, department
                """);
    }

    private static final String FROM = """
             FROM resource_catalog r JOIN departments d ON d.id=r.department_id
             JOIN faculties f ON f.id=d.faculty_id JOIN resource_categories c ON c.id=r.category_id
             WHERE
            """;
    private static final String SUMMARY = """
            SELECT r.id,r.name,r.type,r.location,r.effective_status,c.name AS category,
                   CONCAT(f.name,' / ',d.name) AS department
            """;

    public List<Map<String,String>> list(boolean available) throws SQLException {
        return query(SUMMARY + FROM + scope() + (available ? " AND r.effective_status='Available'" : "")
                + " ORDER BY r.name,r.id", user.id(), user.role(), user.version());
    }

    public Map<String,String> details(long id) throws SQLException {
        var rows = query(SUMMARY + """
                ,r.department_id,r.category_id,r.description,r.capacity,r.status,r.image_type,
                TIME_FORMAT(r.opens_at,'%H:%i') AS opens_at,TIME_FORMAT(r.closes_at,'%H:%i') AS closes_at,
                r.lab_number,r.supervisor,r.workstations,r.activities,r.specifications,r.software,
                r.operating_system,r.equipment_model,r.serial_number,r.instructions,r.training,
                r.room_number,r.facilities
                """ + FROM + scope() + " AND r.id=?", user.id(), user.role(), user.version(), id);
        if (rows.isEmpty()) throw new NoSuchElementException();
        return rows.get(0);
    }

    public ResourceImage image(long id) throws SQLException {
        try (var s = db.prepareStatement("SELECT r.image,r.image_type " + FROM + scope()
                + " AND r.id=? AND r.image IS NOT NULL")) {
            bind(s, user.id(), user.role(), user.version(), id);
            try (var result = s.executeQuery()) {
                if (!result.next()) throw new NoSuchElementException();
                return new ResourceImage(result.getBytes(1), result.getString(2));
            }
        }
    }

    public record BookingInfo(long id, String type, String status, long departmentId,
                              Integer capacity, java.time.LocalTime opens, java.time.LocalTime closes) {}

    // S3 holds the lock through its conflict checks and reservation insert.
    public BookingInfo lockForBooking(long id, java.time.LocalDateTime start, java.time.LocalDateTime end)
            throws SQLException {
        var info = lock(db, id);
        require(!query("SELECT d.id FROM departments d WHERE d.id=? AND " + scope(),
                info.departmentId(), user.id(), user.role(), user.version()).isEmpty());
        if (!"Available".equals(info.status()) || !start.isBefore(end)
                || !start.toLocalDate().equals(end.toLocalDate())
                || start.toLocalTime().isBefore(info.opens()) || end.toLocalTime().isAfter(info.closes())
                || !query("SELECT resource_id FROM resource_maintenance WHERE resource_id=?"
                        + " AND starts_at < ? AND ends_at > ? FOR SHARE", id, end, start).isEmpty()) {
            throw new IllegalArgumentException("Resource unavailable for this interval.");
        }
        return info;
    }

    static BookingInfo lock(Connection db, long id) throws SQLException {
        if (db.getAutoCommit()) throw new IllegalStateException("Start a transaction first.");
        try (var s = db.prepareStatement("SELECT type,status,department_id,capacity,opens_at,closes_at FROM resources WHERE id=? FOR UPDATE")) {
            s.setLong(1, id);
            try (var r = s.executeQuery()) {
                if (!r.next()) throw new NoSuchElementException();
                return new BookingInfo(id, r.getString("type"), r.getString("status"),
                        r.getLong("department_id"), (Integer) r.getObject("capacity"),
                        r.getTime("opens_at").toLocalTime(), r.getTime("closes_at").toLocalTime());
            }
        }
    }

    private void checkDepartment(long department) throws SQLException {
        require(manager());
        if (!system()) {
            require(!query("SELECT user_id FROM resource_admins WHERE user_id=? AND department_id=? FOR SHARE",
                    user.id(), department).isEmpty());
        }
    }

    void checkAccount() throws SQLException {
        require(!db.getAutoCommit());
        require(!query("SELECT id FROM users WHERE id=? AND role=? AND session_version=?"
                + " AND NOT blocked FOR SHARE", user.id(), user.role(), user.version()).isEmpty());
    }

    private void checkWriter() throws SQLException {
        require(manager());
        checkAccount();
    }

    void lockManaged(long id) throws SQLException {
        checkWriter();
        checkDepartment(lock(db, id).departmentId());
    }

    public long save(Long id, Resource resource, ResourceImage image, boolean remove) throws SQLException {
        checkWriter();
        var f = resource.fields;
        if (id != null) {
            var current = lock(db, id);
            checkDepartment(current.departmentId());
            if (!current.type().equals(resource.type)) throw new IllegalArgumentException("Type cannot change.");
        }
        checkDepartment(f.departmentId());
        Map<String,Object> values = new LinkedHashMap<>();
        values.put("name", f.name());
        values.put("description", f.description());
        values.put("location", f.location());
        values.put("department_id", f.departmentId());
        values.put("category_id", f.categoryId());
        values.put("capacity", f.capacity());
        values.put("opens_at", f.opens());
        values.put("closes_at", f.closes());
        // Only factory-defined column names enter SQL. Every submitted value is bound.
        for (var field : model.resource.factory.ResourceFactory.forType(resource.type).fields) {
            values.put(field.key(), resource.details.get(field.key()));
        }
        if (image != null || remove) {
            values.put("image", image == null ? null : image.bytes());
            values.put("image_type", image == null ? null : image.mime());
        }
        values.put("type", resource.type);
        String columns = String.join("=?, ", values.keySet()) + "=?";
        String sql = id == null ? "INSERT INTO resources SET " + columns
                : "UPDATE resources SET " + columns + " WHERE id=?";
        try (var s = db.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            bind(s, values.values().toArray());
            if (id != null) s.setLong(values.size() + 1, id);
            s.executeUpdate();
            if (id != null) return id;
            try (var keys = s.getGeneratedKeys()) {
                if (!keys.next()) throw new SQLException("Missing resource ID");
                return keys.getLong(1);
            }
        }
    }

    public void change(long id, String action) throws SQLException {
        lockManaged(id);
        if (action.equals("/delete")) {
            update("DELETE FROM resources WHERE id=?", id);
            return;
        }
        String status = switch (action) {
            case "/activate" -> "Available";
            case "/deactivate" -> "Inactive";
            case "/unavailable" -> "Unavailable";
            default -> throw new IllegalArgumentException("Invalid action.");
        };
        update("UPDATE resources SET status=? WHERE id=?", status, id);
    }

    public void configure(Map<String,String> form) throws SQLException {
        checkWriter();
        require(system());
        switch (form.getOrDefault("action", "")) {
            case "add" -> update("INSERT INTO resource_categories(name) VALUES (?)",
                    required(form, "name", "Category", 100));
            case "rename" -> update("UPDATE resource_categories SET name=? WHERE id=?",
                    required(form, "name", "Category", 100), id(form.get("id")));
            case "delete" -> update("DELETE FROM resource_categories WHERE id=?", id(form.get("id")));
            case "assign" -> {
                long admin = id(form.get("user_id"));
                require(!query("SELECT id FROM users WHERE id=? AND role=? AND NOT blocked FOR SHARE",
                        admin, LAB_ADMIN).isEmpty());
                update("INSERT INTO resource_admins(user_id,department_id) VALUES (?,?)",
                        admin, id(form.get("department_id")));
            }
            case "revoke" -> update("DELETE FROM resource_admins WHERE user_id=? AND department_id=?",
                    id(form.get("user_id")), id(form.get("department_id")));
            default -> throw new IllegalArgumentException("Invalid action.");
        }
    }
}
