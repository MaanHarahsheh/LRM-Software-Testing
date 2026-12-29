package model.resource;

import java.sql.*;
import java.time.*;
import java.util.UUID;
import model.DatabaseConnection;
import model.User.Account;
import model.reservation.DefaultAvailabilityService;
import model.reservation.ReservationDAO;
import org.junit.*;
import static org.junit.Assert.*;

public class ReservationsTest {
    private static long insert(Connection db, String sql, Object... values) throws SQLException {
        try (var s = db.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            for (int i = 0; i < values.length; i++) s.setObject(i + 1, values[i]);
            s.executeUpdate();
            try (var keys = s.getGeneratedKeys()) {
                assertTrue(keys.next());
                return keys.getLong(1);
            }
        }
    }

    private Account account(Connection db, String role, long department) throws SQLException {
        long id = insert(db, """
                INSERT INTO users(full_name,email,university_id,password_hash,department_id,role)
                VALUES('Test',?,UUID(),'disabled',?,?)
                """, UUID.randomUUID() + "@example.test", department, role);
        return new Account(id, role, 0);
    }

    @Test public void onlyAssignedManagersCanReviewAndConflictsAreRechecked() throws Exception {
        Assume.assumeTrue(Boolean.getBoolean("lrm.integration"));
        try (var db = DatabaseConnection.getConnection()) {
            db.setAutoCommit(false);
            try {
                long faculty = insert(db, "INSERT INTO faculties(name) VALUES(UUID())");
                long dept = insert(db, "INSERT INTO departments(name,faculty_id) VALUES(UUID(),?)", faculty);
                long category = insert(db, "INSERT INTO resource_categories(name) VALUES(UUID())");
                long room = insert(db, """
                        INSERT INTO resources(name,type,department_id,category_id,location,description,
                            opens_at,closes_at,room_number,facilities,capacity)
                        VALUES('Test','Meeting room',?,?,'West','Test','09:00','17:00','5','Screen',12)
                        """, dept, category);
                Account student = account(db, "Student", dept);
                Account reviewer = account(db, Catalog.LAB_ADMIN, dept);
                var requests = new Reservations(db, student);
                var reviews = new Reservations(db, reviewer);
                var catalog = new Catalog(db, reviewer);
                var day = LocalDate.now().plusDays(2);
                var start = LocalTime.of(10, 0);
                var end = start.plusHours(2);
                var availability = new DefaultAvailabilityService();
                assertTrue(availability.isAvailable(db, room, Date.valueOf(day), Time.valueOf(start), Time.valueOf(end), null));
                requests.request(room, day, start, end, "ACADEMIC", "Practice");
                assertFalse(availability.isAvailable(db, room, Date.valueOf(day), Time.valueOf(start), Time.valueOf(end), null));
                var history = new ReservationDAO(db, reviewer);
                assertTrue(history.history(room).isEmpty());
                long id = requests.list(room).get(0).getReservationId();
                assertTrue(reviews.list(room).isEmpty());
                assertThrows(SecurityException.class, () -> reviews.change(room, id, "approve", ""));
                assertThrows(SecurityException.class, () -> requests.change(room, id, "approve", ""));
                catalog.update("INSERT INTO resource_admins(user_id,department_id) VALUES(?,?)", reviewer.id(), dept);
                assertEquals("PENDING_APPROVAL", reviews.list(room).get(0).getStatus());
                assertEquals(room, history.lookupResourceId(id));
                assertEquals("PENDING_APPROVAL", history.history(room).get(0).getNewStatus());
                catalog.change(room, "/unavailable");
                assertThrows(IllegalArgumentException.class, () -> reviews.change(room, id, "approve", ""));
                catalog.change(room, "/activate");
                reviews.change(room, id, "approve", "");
                assertEquals("APPROVED", requests.list(room).get(0).getStatus());
                assertThrows(IllegalArgumentException.class,
                        () -> requests.request(room, day, start.plusHours(1), end, "ACADEMIC", ""));
                requests.change(room, id, "cancel", "");
                requests.request(room, day, start, end, "RESEARCH", "");
                long next = reviews.list(room).get(0).getReservationId();
                reviews.change(room, next, "reject", "Choose another day");
                assertTrue(requests.list(room).stream()
                        .anyMatch(r -> "Choose another day".equals(r.getRejectionReason())));
                assertEquals(3, catalog.query("SELECT history_id FROM reservation_approval_history WHERE reservation_id=?", id).size());
            } finally {
                db.rollback();
            }
        }
    }
}
