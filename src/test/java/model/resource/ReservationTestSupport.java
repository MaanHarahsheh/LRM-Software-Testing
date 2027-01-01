/*
 * Omar - R11-R15
 * Provides servlet doubles and shared MySQL fixtures for reservation tests.
 * Sets up users and resources, captures responses, counts saved rows
 * and supports rollback checks by making history inserts fail.
 */
package model.resource;

import controller.ReservationServlet;
import filter.SessionKeys;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletConfig;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import model.DatabaseConnection;
import model.User.Account;

/** Shared test harness and disposable MySQL fixture for Student 3 (R11-R15). */
final class ReservationTestSupport {
    static final String TRIGGER_NAME = "s3_force_hist_fail";

    private ReservationTestSupport() {}

    static final class ResponseCapture {
        int status = 200;
        String redirect;
        String forwardedTo;
        String errorMessage;
        String loggedMessage;
        Throwable loggedError;
    }

    static ReservationServlet newInitializedServlet(ResponseCapture out) throws Exception {
        ServletContext ctx = proxy(ServletContext.class, (p, m, args) -> {
            if ("log".equals(m.getName()) && args != null) {
                out.loggedMessage = String.valueOf(args[0]);
                if (args.length > 1 && args[1] instanceof Throwable t) out.loggedError = t;
                return null;
            }
            return defaultValue(m.getReturnType());
        });
        ServletConfig cfg = proxy(ServletConfig.class, (p, m, args) -> switch (m.getName()) {
            case "getServletName" -> "ReservationServlet";
            case "getServletContext" -> ctx;
            case "getInitParameterNames" -> Collections.emptyEnumeration();
            default -> defaultValue(m.getReturnType());
        });
        ReservationServlet servlet = new ReservationServlet();
        servlet.init(cfg);
        return servlet;
    }

    static ResponseCapture post(String pathInfo, Account actor, String sessionToken,
                                Map<String, String> params) throws Exception {
        ResponseCapture out = new ResponseCapture();
        ReservationServlet servlet = newInitializedServlet(out);

        Map<String, Object> sessionAttrs = new HashMap<>();
        if (sessionToken != null) sessionAttrs.put(SessionKeys.FORM_TOKEN, sessionToken);
        HttpSession session = proxy(HttpSession.class, (p, m, args) -> switch (m.getName()) {
            case "getId" -> "s3-test-session";
            case "getAttribute" -> sessionAttrs.get(args[0]);
            case "setAttribute" -> { sessionAttrs.put((String) args[0], args[1]); yield null; }
            case "removeAttribute" -> { sessionAttrs.remove(args[0]); yield null; }
            case "getAttributeNames" -> Collections.enumeration(sessionAttrs.keySet());
            default -> defaultValue(m.getReturnType());
        });

        Map<String, Object> reqAttrs = new HashMap<>();
        if (actor != null) reqAttrs.put("account", actor);
        Cookie[] cookies = { new Cookie("JSESSIONID", "s3-test-session") };

        HttpServletRequest req = proxy(HttpServletRequest.class, (p, m, args) -> switch (m.getName()) {
            case "getMethod" -> "POST";
            case "getPathInfo" -> pathInfo;
            case "getContextPath" -> "/L.R.M";
            case "getCharacterEncoding" -> "UTF-8";
            case "setCharacterEncoding" -> null;
            case "getParameter" -> params.get(args[0]);
            case "getParameterValues" -> params.containsKey(args[0])
                    ? new String[] { params.get(args[0]) } : null;
            case "getParameterNames" -> Collections.enumeration(params.keySet());
            case "getCookies" -> cookies;
            case "getSession" -> session;
            case "getAttribute" -> reqAttrs.get(args[0]);
            case "setAttribute" -> {
                if (args[1] == null) reqAttrs.remove(args[0]);
                else reqAttrs.put((String) args[0], args[1]);
                yield null;
            }
            case "removeAttribute" -> { reqAttrs.remove(args[0]); yield null; }
            case "getAttributeNames" -> Collections.enumeration(reqAttrs.keySet());
            case "getRequestDispatcher" -> {
                String target = (String) args[0];
                yield proxy(RequestDispatcher.class, (dp, dm, dargs) -> {
                    if ("forward".equals(dm.getName())) out.forwardedTo = target;
                    return null;
                });
            }
            default -> defaultValue(m.getReturnType());
        });

        HttpServletResponse res = proxy(HttpServletResponse.class, (p, m, args) -> switch (m.getName()) {
            case "setStatus" -> { out.status = (Integer) args[0]; yield null; }
            case "getStatus" -> out.status;
            case "sendRedirect" -> { out.status = 302; out.redirect = (String) args[0]; yield null; }
            case "encodeRedirectURL" -> args[0];
            default -> defaultValue(m.getReturnType());
        });

        servlet.service(req, res);
        Object err = reqAttrs.get("error");
        out.errorMessage = err == null ? null : err.toString();
        return out;
    }

    static int countRowsForResource(Connection conn, String table, long resourceId) throws SQLException {
        String sql = "reservations".equals(table)
                ? "SELECT COUNT(*) FROM reservations WHERE resource_id = ?"
                : "SELECT COUNT(*) FROM reservation_approval_history h "
                + "JOIN reservations r ON r.reservation_id = h.reservation_id WHERE r.resource_id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, resourceId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    static void installHistoryFailureTrigger(long blockedUserId) throws SQLException {
        dropHistoryFailureTrigger();
        String sql = "CREATE TRIGGER " + TRIGGER_NAME
                + " BEFORE INSERT ON reservation_approval_history FOR EACH ROW"
                + " BEGIN"
                + "   IF NEW.action_by = " + blockedUserId + " THEN"
                + "     SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'forced history failure';"
                + "   END IF;"
                + " END";
        try (Connection c = DatabaseConnection.getConnection();
             Statement st = c.createStatement()) {
            st.execute(sql);
        }
    }

    static void dropHistoryFailureTrigger() {
        try (Connection c = DatabaseConnection.getConnection();
             Statement st = c.createStatement()) {
            st.execute("DROP TRIGGER IF EXISTS " + TRIGGER_NAME);
        } catch (SQLException ignored) {
            // Cleanup best-effort
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type }, (p, m, args) -> {
            if (m.getDeclaringClass() == Object.class) {
                return switch (m.getName()) {
                    case "equals" -> p == args[0];
                    case "hashCode" -> System.identityHashCode(p);
                    case "toString" -> "TestProxy[" + type.getSimpleName() + "]";
                    default -> null;
                };
            }
            return handler.invoke(p, m, args);
        });
    }

    private static Object defaultValue(Class<?> returnType) {
        if (returnType == boolean.class) return false;
        if (returnType == int.class) return 0;
        if (returnType == long.class) return 0L;
        if (returnType == byte.class) return (byte) 0;
        if (returnType == short.class) return (short) 0;
        if (returnType == char.class) return '\0';
        if (returnType == float.class) return 0f;
        if (returnType == double.class) return 0d;
        return null;
    }

    static final class Fixture {
        final String tag = "s3_" + UUID.randomUUID().toString().substring(0, 8);
        final long deptA;
        final long deptB;
        final long categoryId;
        final Account student1;
        final Account student2;
        final Account faculty;
        final Account labAdminA;
        final Account labAdminB;
        final Account sysAdmin;
        final long resA;
        final long resAllDay;
        final long resSecondA;
        final long resUnavailable;
        final long resOtherDept;

        private Fixture(long deptA, long deptB, long categoryId,
                        Account student1, Account student2, Account faculty,
                        Account labAdminA, Account labAdminB, Account sysAdmin,
                        long resA, long resAllDay, long resSecondA,
                        long resUnavailable, long resOtherDept) {
            this.deptA = deptA;
            this.deptB = deptB;
            this.categoryId = categoryId;
            this.student1 = student1;
            this.student2 = student2;
            this.faculty = faculty;
            this.labAdminA = labAdminA;
            this.labAdminB = labAdminB;
            this.sysAdmin = sysAdmin;
            this.resA = resA;
            this.resAllDay = resAllDay;
            this.resSecondA = resSecondA;
            this.resUnavailable = resUnavailable;
            this.resOtherDept = resOtherDept;
        }

        static Fixture create() throws SQLException {
            String tag = "s3_" + UUID.randomUUID().toString().substring(0, 8);
            try (Connection c = DatabaseConnection.getConnection()) {
                c.setAutoCommit(true);
                long[] depts = fetchTwoDepartments(c);
                long deptA = depts[0];
                long deptB = depts[1];
                long catId = insertCategory(c, "CAT_" + tag);

                Account s1 = insertUser(c, tag, "s1", deptA, "Student");
                Account s2 = insertUser(c, tag, "s2", deptA, "Student");
                Account fac = insertUser(c, tag, "fac", deptA, "Faculty Member");
                Account laA = insertUser(c, tag, "laA", deptA, "Laboratory Administrator");
                Account laB = insertUser(c, tag, "laB", deptB, "Laboratory Administrator");
                Account sys = insertUser(c, tag, "sys", deptA, "System Administrator");
                assignAdmin(c, laA.id(), deptA);
                assignAdmin(c, laB.id(), deptB);

                long resA = insertLab(c, tag + "_resA", deptA, catId, "Available", "08:00:00", "20:00:00");
                long resAllDay = insertLab(c, tag + "_allDay", deptA, catId, "Available", "00:00:00", "23:59:00");
                long resSecondA = insertLab(c, tag + "_resA2", deptA, catId, "Available", "08:00:00", "20:00:00");
                long resUnavail = insertLab(c, tag + "_unavail", deptA, catId, "Unavailable", "08:00:00", "20:00:00");
                long resOther = insertLab(c, tag + "_other", deptB, catId, "Available", "08:00:00", "20:00:00");

                return new Fixture(deptA, deptB, catId, s1, s2, fac, laA, laB, sys,
                        resA, resAllDay, resSecondA, resUnavail, resOther);
            }
        }

        void clearBookings() throws SQLException {
            try (Connection c = DatabaseConnection.getConnection();
                 PreparedStatement ps = c.prepareStatement(
                         "DELETE FROM reservations WHERE resource_id IN (?,?,?,?,?)")) {
                ps.setLong(1, resA);
                ps.setLong(2, resAllDay);
                ps.setLong(3, resSecondA);
                ps.setLong(4, resUnavailable);
                ps.setLong(5, resOtherDept);
                ps.executeUpdate();
            }
        }

        long insertReservation(long userId, long resourceId, LocalDate day,
                               LocalTime start, LocalTime end, String purpose,
                               String status) throws SQLException {
            String sql = "INSERT INTO reservations(user_id,resource_id,reservation_date,start_time,end_time,purpose,notes,status) "
                    + "VALUES(?,?,?,?,?,?,?,?)";
            try (Connection c = DatabaseConnection.getConnection();
                 PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setLong(1, userId);
                ps.setLong(2, resourceId);
                ps.setObject(3, day);
                ps.setObject(4, start);
                ps.setObject(5, end);
                ps.setString(6, purpose);
                ps.setString(7, "fixture");
                ps.setString(8, status);
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    keys.next();
                    return keys.getLong(1);
                }
            }
        }

        void cleanup() {
            dropHistoryFailureTrigger();
            try (Connection c = DatabaseConnection.getConnection()) {
                c.setAutoCommit(true);
                exec(c, "DELETE FROM reservations WHERE resource_id IN (?,?,?,?,?) OR user_id IN (?,?,?,?,?,?)",
                        resA, resAllDay, resSecondA, resUnavailable, resOtherDept,
                        student1.id(), student2.id(), faculty.id(), labAdminA.id(), labAdminB.id(), sysAdmin.id());
                exec(c, "DELETE FROM resource_maintenance WHERE resource_id IN (?,?,?,?,?)",
                        resA, resAllDay, resSecondA, resUnavailable, resOtherDept);
                exec(c, "DELETE FROM resources WHERE id IN (?,?,?,?,?)",
                        resA, resAllDay, resSecondA, resUnavailable, resOtherDept);
                exec(c, "DELETE FROM resource_admins WHERE user_id IN (?,?)", labAdminA.id(), labAdminB.id());
                exec(c, "DELETE FROM users WHERE id IN (?,?,?,?,?,?)",
                        student1.id(), student2.id(), faculty.id(), labAdminA.id(), labAdminB.id(), sysAdmin.id());
                exec(c, "DELETE FROM resource_categories WHERE id = ?", categoryId);
            } catch (SQLException e) {
                System.err.println("Cleanup warning: " + e.getMessage());
            }
        }

        private static long[] fetchTwoDepartments(Connection c) throws SQLException {
            try (Statement st = c.createStatement();
                 ResultSet rs = st.executeQuery("SELECT id FROM departments ORDER BY id LIMIT 2")) {
                if (!rs.next()) throw new IllegalStateException("No departments found. Run database/init.sql first.");
                long first = rs.getLong(1);
                if (!rs.next()) throw new IllegalStateException("Need at least 2 departments. Run database/init.sql.");
                return new long[] { first, rs.getLong(1) };
            }
        }

        private static long insertCategory(Connection c, String name) throws SQLException {
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO resource_categories(name) VALUES(?)", Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, name);
                ps.executeUpdate();
                try (ResultSet k = ps.getGeneratedKeys()) { k.next(); return k.getLong(1); }
            }
        }

        private static Account insertUser(Connection c, String tag, String suffix,
                                          long deptId, String role) throws SQLException {
            String sql = "INSERT INTO users(full_name,email,university_id,password_hash,department_id,role,approval_status,blocked,session_version) "
                    + "VALUES(?,?,?,?,?,?,'APPROVED',FALSE,0)";
            try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, "Test " + suffix + " " + tag);
                ps.setString(2, tag + "." + suffix + "@test.uni.edu");
                ps.setString(3, (tag + "_" + suffix).toUpperCase());
                ps.setString(4, "DISPOSABLE_TEST_HASH");
                ps.setLong(5, deptId);
                ps.setString(6, role);
                ps.executeUpdate();
                try (ResultSet k = ps.getGeneratedKeys()) {
                    k.next();
                    return new Account(k.getLong(1), role, 0L);
                }
            }
        }

        private static void assignAdmin(Connection c, long userId, long deptId) throws SQLException {
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO resource_admins(user_id,department_id) VALUES(?,?)")) {
                ps.setLong(1, userId);
                ps.setLong(2, deptId);
                ps.executeUpdate();
            }
        }

        private static long insertLab(Connection c, String name, long deptId, long catId,
                                      String status, String opens, String closes) throws SQLException {
            String sql = "INSERT INTO resources(department_id,category_id,name,description,location,type,"
                    + "opens_at,closes_at,status,lab_number,supervisor,workstations,activities) "
                    + "VALUES(?,?,?,?,?,'Laboratory',?,?,?,?,?,?,?)";
            try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setLong(1, deptId);
                ps.setLong(2, catId);
                ps.setString(3, name);
                ps.setString(4, "Disposable test resource");
                ps.setString(5, "Test Bldg");
                ps.setString(6, opens);
                ps.setString(7, closes);
                ps.setString(8, status);
                ps.setString(9, "L-1");
                ps.setString(10, "Test Supervisor");
                ps.setInt(11, 10);
                ps.setString(12, "Testing");
                ps.executeUpdate();
                try (ResultSet k = ps.getGeneratedKeys()) { k.next(); return k.getLong(1); }
            }
        }

        private static void exec(Connection c, String sql, long... ids) throws SQLException {
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                for (int i = 0; i < ids.length; i++) ps.setLong(i + 1, ids[i]);
                ps.executeUpdate();
            }
        }
    }
}