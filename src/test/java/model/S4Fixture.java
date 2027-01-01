/*
 * Manaf - R16-R20
 * Provides shared database setup and cleanup for the resource and
 * reservation tests. Creates users, rooms and bookings and supplies
 * helpers to check availability, review decisions and history entries.
 */
package model;

import java.sql.*;
import java.time.*;
import java.util.*;
import model.User.Account;
import model.resource.Catalog;
import model.reservation.DefaultAvailabilityService;
import org.junit.*;
import org.junit.rules.TestName;
import static org.junit.Assert.*;

/** Only the Student4SuiteTest runner initializes an empty, dedicated local schema. */
public abstract class S4Fixture {
    public static String baseUrl;
    protected static final int STUDENT = 1, PEER = 2, FACULTY = 3, LAB = 4, OTHER = 5, SYSTEM = 6, VISITOR = 7;
    protected static final String PENDING = "PENDING_APPROVAL";
    private static final String PASSWORD = UUID.randomUUID().toString();
    private static String hash;
    protected Connection db;
    protected LocalDate day;
    protected final DefaultAvailabilityService service = new DefaultAvailabilityService();
    @Rule public final TestName name = new TestName();

    @Before public void prepare() throws Exception {
        Assume.assumeTrue("Run the isolated student4/pom.xml suite", baseUrl != null);
        if (hash == null) hash = PasswordHash.create(PASSWORD.toCharArray());
        day = LocalDate.now().plusDays(2);
        db = DatabaseConnection.getConnection();
        assertEquals("lrm_s4_test", db.getCatalog());
        update("INSERT INTO faculties(id,name) VALUES (1,'Test faculty')");
        update("INSERT INTO departments(id,faculty_id,name) VALUES (1,1,'A'),(2,1,'B')");
        update("INSERT INTO resource_categories(id,name) VALUES (1,'Rooms')");
        user(STUDENT, 1, "Student");
        user(PEER, 1, "Student");
        user(FACULTY, 1, "Faculty Member");
        user(LAB, 2, Catalog.LAB_ADMIN);
        user(OTHER, 1, Catalog.LAB_ADMIN);
        user(SYSTEM, 2, User.SYSTEM_ADMIN);
        user(VISITOR, 2, "Student");
        update("INSERT INTO resource_admins(user_id,department_id) VALUES (4,1),(5,2)");
        room(1, 1, "Atlas", "Available");
        room(2, 1, "Birch", "Unavailable");
        room(3, 1, "Cedar", "Inactive");
        room(4, 1, "Delta", "Available");
        room(5, 2, "East", "Available");
    }

    @After public void release() throws Exception {
        if (db == null) return;
        try (var c = db) {
            if (!c.getAutoCommit()) {
                c.rollback();
                c.setAutoCommit(true);
            }
            assertEquals("lrm_s4_test", c.getCatalog());
            for (String t : List.of("reservation_approval_history", "reservations", "resource_maintenance",
                    "resources", "resource_admins", "resource_categories", "users", "departments", "faculties"))
                update("DELETE FROM " + t);
        }
    }

    protected void observed(String result) {
        System.out.println("OBS | " + name.getMethodName() + " | " + result);
    }

    private void user(int id, int dept, String role) throws SQLException {
        update("""
            INSERT INTO users(id,full_name,email,university_id,password_hash,department_id,role)
            VALUES(?,?,?,?,?,?,?)
            """, id, "Actor " + id, email(id), "S4-" + id, hash, dept, role);
    }

    protected void room(int id, int dept, String title, String status) throws SQLException {
        update("""
            INSERT INTO resources(id,department_id,category_id,name,description,location,type,capacity,
                opens_at,closes_at,status,room_number,facilities)
            VALUES(?,?,1,?,'Test room','West','Meeting room',8,'08:00','18:00',?,?,'Projector')
            """, id, dept, title, status, "Room " + id);
    }

    private static String email(int id) { return "s4-" + id + "@example.test"; }
    protected S4Web login(int id) throws Exception { return new S4Web(email(id), PASSWORD); }
    protected Account actor(int id) throws SQLException {
        return new Account(id, scalar("SELECT role FROM users WHERE id=?", id), 0);
    }

    private PreparedStatement bind(String sql, Object... args) throws SQLException {
        var ps = db.prepareStatement(sql);
        for (int i = 0; i < args.length; i++) ps.setObject(i + 1, args[i]);
        return ps;
    }

    protected void update(String sql, Object... args) throws SQLException {
        try (var ps = bind(sql, args)) { ps.executeUpdate(); }
    }

    protected String scalar(String sql, Object... args) throws SQLException {
        try (var ps = bind(sql, args); var rs = ps.executeQuery()) {
            assertTrue(sql, rs.next());
            String result = rs.getString(1);
            assertFalse("Expected one row: " + sql, rs.next());
            return result;
        }
    }

    protected void maintenance(int room, String start, String end) throws SQLException {
        update("INSERT INTO resource_maintenance VALUES(?,?,?)", room,
                day.atTime(LocalTime.parse(start)), day.atTime(LocalTime.parse(end)));
    }

    protected void booking(int id, int owner, int room, String from, String to, String state) throws SQLException {
        update("""
            INSERT INTO reservations(reservation_id,user_id,resource_id,reservation_date,start_time,end_time,status,purpose)
            VALUES(?,?,?,?,?,?,?,'ACADEMIC')
            """, id, owner, room, day, from, to, state);
    }

    protected void pending() throws SQLException {
        booking(101, STUDENT, 1, "10:00", "11:00", PENDING);
        update("INSERT INTO reservation_approval_history(history_id,reservation_id,action_by,new_status) "
                + "VALUES(1,101,1,?)", PENDING);
    }

    protected boolean free(int room, String start, String end, Integer exclude) throws SQLException {
        return service.isAvailable(db, room, java.sql.Date.valueOf(day),
                Time.valueOf(LocalTime.parse(start)), Time.valueOf(LocalTime.parse(end)), exclude);
    }

    // Fail the final audit INSERT, after the servlet's first write, to verify rollback.
    protected void failHistoryInsert() throws SQLException {
        // The constraint allows all existing rows but rejects the next event.
        // It needs only schema-level ALTER permission, even when binary logging is enabled.
        boolean empty = "0".equals(scalar("SELECT COUNT(*) FROM reservation_approval_history"));
        String allowed = empty ? "REJECTED" : "PENDING_APPROVAL";
        try (var s = db.createStatement()) {
            s.execute("ALTER TABLE reservation_approval_history ADD CONSTRAINT s4_fail "
                    + "CHECK (new_status = '" + allowed + "')");
        }
    }

    protected void restoreInsert() throws SQLException {
        try (var s = db.createStatement()) {
            s.execute("ALTER TABLE reservation_approval_history DROP CHECK s4_fail");
        }
    }

    protected String verifyDecision(S4Web.Reply response, int code, int reviewer, String state, String reason)
            throws SQLException {
        if (code == 302) response.redirect("/reservation/list");
        else response.expect(code);
        String actual = scalar("SELECT status FROM reservations WHERE reservation_id=101");
        assertEquals(state, actual);
        assertEquals(reason, scalar("SELECT rejection_reason FROM reservations WHERE reservation_id=101"));
        String count = scalar("SELECT COUNT(*) FROM reservation_approval_history WHERE reservation_id=101");
        assertEquals(code == 302 ? "2" : "1", count);
        assertEquals("1", scalar("SELECT COUNT(*) FROM reservation_approval_history WHERE history_id=1 "
                + "AND reservation_id=101 AND action_by=1 AND old_status IS NULL AND new_status=? AND comment IS NULL",
                PENDING));
        if (code == 302) {
            assertEquals("1", scalar("SELECT COUNT(*) FROM reservation_approval_history WHERE reservation_id=101 "
                    + "AND old_status=? AND new_status=? AND action_by=? AND comment <=> ?",
                    PENDING, state, reviewer, reason));
            assertEquals(reason, scalar("SELECT comment FROM reservation_approval_history "
                    + "WHERE reservation_id=101 AND old_status IS NOT NULL"));
        }
        return response.status() + " / " + actual + " / events=" + count;
    }
}
