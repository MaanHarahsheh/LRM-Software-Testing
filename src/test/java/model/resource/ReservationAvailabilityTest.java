/*
 * Omar - R12
 * Checks which time slots the reservation servlet and availability
 * service accept. Covers operating hours, access restrictions,
 * overlapping bookings and slots that meet at a boundary.
 */
package model.resource;

import static org.junit.Assert.*;
import java.sql.Connection;
import java.sql.Date;
import java.sql.Time;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.Map;
import model.DatabaseConnection;
import model.reservation.DefaultAvailabilityService;
import model.resource.ReservationTestSupport.Fixture;
import model.resource.ReservationTestSupport.ResponseCapture;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

/** R12: Reject unavailable, invalid, out-of-hours, past, and overlapping reservation intervals. */
public class ReservationAvailabilityTest {
    private static final String TOKEN = "s3-valid-token";
    private static Fixture fix;
    private static LocalDate day;

    @BeforeClass
    public static void setupFixture() throws Exception {
        fix = Fixture.create();
        day = LocalDate.now().plusDays(7);
    }

    @AfterClass
    public static void cleanupFixture() {
        if (fix != null) fix.cleanup();
    }

    @Before
    public void resetBookings() throws Exception {
        fix.clearBookings();
    }

    private Map<String, String> params(long resId, LocalDate d, String start, String end) {
        Map<String, String> p = new HashMap<>();
        p.put("resourceId", String.valueOf(resId));
        p.put("date", d.toString());
        p.put("start", start);
        p.put("end", end);
        p.put("token", TOKEN);
        p.put("notes", "");
        return p;
    }

    @Test // R12-EP-01 / ST-01
    public void ep01_validSlotWithinHoursAccepted() throws Exception {
        ResponseCapture r = ReservationTestSupport.post(
                "/create", fix.student1, TOKEN, params(fix.resA, day, "10:00", "11:00"));
        try (Connection v = DatabaseConnection.getConnection()) {
            int rr = ReservationTestSupport.countRowsForResource(v, "reservations", fix.resA);
            int hr = ReservationTestSupport.countRowsForResource(v, "history", fix.resA);
            System.out.printf("[R12-EP-01] HTTP=%d r=%d h=%d%n", r.status, rr, hr);
            assertEquals(302, r.status);
            assertEquals(1, rr);
            assertEquals(1, hr);
        }
    }

    @Test // R12-EP-02 / BR-01
    public void ep02_unavailableResourceRejected() throws Exception {
        ResponseCapture r = ReservationTestSupport.post(
                "/create", fix.student1, TOKEN, params(fix.resUnavailable, day, "10:00", "11:00"));
        try (Connection v = DatabaseConnection.getConnection()) {
            int rr = ReservationTestSupport.countRowsForResource(v, "reservations", fix.resUnavailable);
            int hr = ReservationTestSupport.countRowsForResource(v, "history", fix.resUnavailable);
            System.out.printf("[R12-EP-02] HTTP=%d r=%d h=%d%n", r.status, rr, hr);
            assertEquals(400, r.status);
            assertEquals("Resource unavailable for this interval.", r.errorMessage);
            assertEquals(0, rr);
            assertEquals(0, hr);
        }
    }

    @Test // R12-EP-03 / BR-01
    public void ep03_otherDepartmentResourceForbidden() throws Exception {
        ResponseCapture r = ReservationTestSupport.post(
                "/create", fix.student1, TOKEN, params(fix.resOtherDept, day, "10:00", "11:00"));
        try (Connection v = DatabaseConnection.getConnection()) {
            int rr = ReservationTestSupport.countRowsForResource(v, "reservations", fix.resOtherDept);
            System.out.printf("[R12-EP-03] HTTP=%d r=%d%n", r.status, rr);
            assertEquals(403, r.status);
            assertEquals(0, rr);
        }
    }

    @Test // R12-EP-04 / BR-02
    public void ep04_pastDateRejected() throws Exception {
        LocalDate yesterday = LocalDate.now().minusDays(1);
        ResponseCapture r = ReservationTestSupport.post(
                "/create", fix.student1, TOKEN, params(fix.resA, yesterday, "10:00", "11:00"));
        try (Connection v = DatabaseConnection.getConnection()) {
            int rr = ReservationTestSupport.countRowsForResource(v, "reservations", fix.resA);
            System.out.printf("[R12-EP-04] HTTP=%d r=%d err=%s%n", r.status, rr, r.errorMessage);
            assertEquals(400, r.status);
            assertEquals("Choose a start time in the future.", r.errorMessage);
            assertEquals(0, rr);
        }
    }

    @Test // R12-EP-05 / BR-03
    public void ep05_startAfterEndRejected() throws Exception {
        ResponseCapture r = ReservationTestSupport.post(
                "/create", fix.student1, TOKEN, params(fix.resA, day, "12:00", "11:00"));
        try (Connection v = DatabaseConnection.getConnection()) {
            int rr = ReservationTestSupport.countRowsForResource(v, "reservations", fix.resA);
            System.out.printf("[R12-EP-05] HTTP=%d r=%d%n", r.status, rr);
            assertEquals(400, r.status);
            assertEquals(0, rr);
        }
    }

    @Test // R12-EP-06 / BR-03
    public void ep06_startEqualsEndRejected() throws Exception {
        ResponseCapture r = ReservationTestSupport.post(
                "/create", fix.student1, TOKEN, params(fix.resA, day, "11:00", "11:00"));
        try (Connection v = DatabaseConnection.getConnection()) {
            int rr = ReservationTestSupport.countRowsForResource(v, "reservations", fix.resA);
            System.out.printf("[R12-EP-06] HTTP=%d r=%d%n", r.status, rr);
            assertEquals(400, r.status);
            assertEquals(0, rr);
        }
    }

    @Test // R12-EP-07 / BR-04
    public void ep07_conflictWithPendingRejected() throws Exception {
        fix.insertReservation(fix.student1.id(), fix.resA, day,
                LocalTime.of(10, 0), LocalTime.of(12, 0), "ACADEMIC", "PENDING_APPROVAL");
        ResponseCapture r = ReservationTestSupport.post(
                "/create", fix.student2, TOKEN, params(fix.resA, day, "11:00", "13:00"));
        try (Connection v = DatabaseConnection.getConnection()) {
            int rr = ReservationTestSupport.countRowsForResource(v, "reservations", fix.resA);
            int hr = ReservationTestSupport.countRowsForResource(v, "history", fix.resA);
            System.out.printf("[R12-EP-07] HTTP=%d r=%d h=%d%n", r.status, rr, hr);
            assertEquals(400, r.status);
            assertEquals("That time is already requested or booked. Choose another time.", r.errorMessage);
            assertEquals(1, rr);
            assertEquals(0, hr);
        }
    }

    @Test // R12-EP-08 / BR-04
    public void ep08_conflictWithApprovedRejected() throws Exception {
        fix.insertReservation(fix.student1.id(), fix.resA, day,
                LocalTime.of(10, 0), LocalTime.of(12, 0), "ACADEMIC", "APPROVED");
        ResponseCapture r = ReservationTestSupport.post(
                "/create", fix.student2, TOKEN, params(fix.resA, day, "10:30", "11:30"));
        try (Connection v = DatabaseConnection.getConnection()) {
            int rr = ReservationTestSupport.countRowsForResource(v, "reservations", fix.resA);
            System.out.printf("[R12-EP-08] HTTP=%d r=%d%n", r.status, rr);
            assertEquals(400, r.status);
            assertEquals(1, rr);
        }
    }

    @Test // R12-EP-09 / BR-04
    public void ep09_rejectedAndCancelledDoNotBlock() throws Exception {
        fix.insertReservation(fix.student1.id(), fix.resA, day,
                LocalTime.of(10, 0), LocalTime.of(11, 0), "ACADEMIC", "REJECTED");
        fix.insertReservation(fix.student1.id(), fix.resA, day,
                LocalTime.of(11, 0), LocalTime.of(12, 0), "ACADEMIC", "CANCELLED");
        ResponseCapture r = ReservationTestSupport.post(
                "/create", fix.student2, TOKEN, params(fix.resA, day, "10:00", "12:00"));
        try (Connection v = DatabaseConnection.getConnection()) {
            int rr = ReservationTestSupport.countRowsForResource(v, "reservations", fix.resA);
            int hr = ReservationTestSupport.countRowsForResource(v, "history", fix.resA);
            System.out.printf("[R12-EP-09] HTTP=%d r=%d h=%d%n", r.status, rr, hr);
            assertEquals(302, r.status);
            assertEquals(3, rr);
            assertEquals(1, hr);
        }
    }

    @Test // R12-EP-10 / BR-05 (seconds != 0 check via Reservations.request)
    public void ep10_secondsNonZeroRejected() throws Exception {
        String msg = null;
        try (Connection c = DatabaseConnection.getConnection()) {
            c.setAutoCommit(false);
            try {
                new Reservations(c, fix.student1).request(
                        fix.resA, day, LocalTime.of(10, 0, 1), LocalTime.of(11, 0, 0), "ACADEMIC", "");
                fail("Expected IllegalArgumentException for non-zero seconds");
            } catch (IllegalArgumentException ex) {
                msg = ex.getMessage();
                c.rollback();
            }
        }
        try (Connection v = DatabaseConnection.getConnection()) {
            int rr = ReservationTestSupport.countRowsForResource(v, "reservations", fix.resA);
            System.out.printf("[R12-EP-10] r=%d err=%s%n", rr, msg);
            assertEquals("Enter a valid date and times in hours and minutes.", msg);
            assertEquals(0, rr);
        }
    }

    @Test // R12-EP-11 / ST-02 (DefaultAvailabilityService direct checks)
    public void ep11_availabilityServiceDirectChecks() throws Exception {
        DefaultAvailabilityService svc = new DefaultAvailabilityService();
        Date sqlDay = Date.valueOf(day);
        try (Connection c = DatabaseConnection.getConnection()) {
            assertFalse(svc.isAvailable(c, fix.resA, null, Time.valueOf("10:00:00"), Time.valueOf("11:00:00"), null));
            assertFalse(svc.isAvailable(c, fix.resA, sqlDay, Time.valueOf("11:00:00"), Time.valueOf("10:00:00"), null));
            assertFalse(svc.isAvailable(c, fix.resA, Date.valueOf(LocalDate.now().minusDays(1)),
                    Time.valueOf("10:00:00"), Time.valueOf("11:00:00"), null));
            assertFalse(svc.isAvailable(c, fix.resUnavailable, sqlDay, Time.valueOf("10:00:00"), Time.valueOf("11:00:00"), null));
            assertFalse(svc.isAvailable(c, fix.resA, sqlDay, Time.valueOf("07:59:00"), Time.valueOf("09:00:00"), null));
            assertTrue(svc.isAvailable(c, fix.resA, sqlDay, Time.valueOf("10:00:00"), Time.valueOf("11:00:00"), null));

            long existingId = fix.insertReservation(fix.student1.id(), fix.resA, day,
                    LocalTime.of(10, 0), LocalTime.of(11, 0), "ACADEMIC", "APPROVED");
            assertFalse(svc.isAvailable(c, fix.resA, sqlDay, Time.valueOf("10:00:00"), Time.valueOf("11:00:00"), null));
            assertTrue(svc.isAvailable(c, fix.resA, sqlDay, Time.valueOf("10:00:00"), Time.valueOf("11:00:00"), (int) existingId));
        }
        assertFalse(svc.isAvailableReadOnly(fix.resA, sqlDay, Time.valueOf("10:00:00"), Time.valueOf("11:00:00")));
        assertTrue(svc.isAvailableReadOnly(fix.resA, sqlDay, Time.valueOf("11:00:00"), Time.valueOf("12:00:00")));
        System.out.println("[R12-EP-11] directSvc=OK exclude=OK readOnly=OK");
    }

    @Test // R12-BVA-01
    public void bva01_exactOpeningAndClosingAccepted() throws Exception {
        ResponseCapture r = ReservationTestSupport.post(
                "/create", fix.student1, TOKEN, params(fix.resA, day, "08:00", "20:00"));
        try (Connection v = DatabaseConnection.getConnection()) {
            int rr = ReservationTestSupport.countRowsForResource(v, "reservations", fix.resA);
            System.out.printf("[R12-BVA-01] HTTP=%d r=%d%n", r.status, rr);
            assertEquals(302, r.status);
            assertEquals(1, rr);
        }
    }

    @Test // R12-BVA-02
    public void bva02_oneMinuteBeforeOpeningRejected() throws Exception {
        ResponseCapture r = ReservationTestSupport.post(
                "/create", fix.student1, TOKEN, params(fix.resA, day, "07:59", "09:00"));
        try (Connection v = DatabaseConnection.getConnection()) {
            int rr = ReservationTestSupport.countRowsForResource(v, "reservations", fix.resA);
            System.out.printf("[R12-BVA-02] HTTP=%d r=%d%n", r.status, rr);
            assertEquals(400, r.status);
            assertEquals(0, rr);
        }
    }

    @Test // R12-BVA-03
    public void bva03_oneMinuteAfterClosingRejected() throws Exception {
        ResponseCapture r = ReservationTestSupport.post(
                "/create", fix.student1, TOKEN, params(fix.resA, day, "19:00", "20:01"));
        try (Connection v = DatabaseConnection.getConnection()) {
            int rr = ReservationTestSupport.countRowsForResource(v, "reservations", fix.resA);
            System.out.printf("[R12-BVA-03] HTTP=%d r=%d%n", r.status, rr);
            assertEquals(400, r.status);
            assertEquals(0, rr);
        }
    }

    @Test // R12-BVA-04
    public void bva04_backToBackSlotsAccepted() throws Exception {
        fix.insertReservation(fix.student1.id(), fix.resA, day,
                LocalTime.of(10, 0), LocalTime.of(11, 0), "ACADEMIC", "APPROVED");
        ResponseCapture before = ReservationTestSupport.post(
                "/create", fix.student2, TOKEN, params(fix.resA, day, "09:00", "10:00"));
        ResponseCapture after = ReservationTestSupport.post(
                "/create", fix.student2, TOKEN, params(fix.resA, day, "11:00", "12:00"));
        try (Connection v = DatabaseConnection.getConnection()) {
            int rr = ReservationTestSupport.countRowsForResource(v, "reservations", fix.resA);
            int hr = ReservationTestSupport.countRowsForResource(v, "history", fix.resA);
            System.out.printf("[R12-BVA-04] before=%d after=%d r=%d h=%d%n", before.status, after.status, rr, hr);
            assertEquals(302, before.status);
            assertEquals(302, after.status);
            assertEquals(3, rr);
            assertEquals(2, hr);
        }
    }

    @Test // R12-BVA-05
    public void bva05_oneMinuteOverlapRejected() throws Exception {
        fix.insertReservation(fix.student1.id(), fix.resA, day,
                LocalTime.of(10, 0), LocalTime.of(11, 0), "ACADEMIC", "APPROVED");
        ResponseCapture left = ReservationTestSupport.post(
                "/create", fix.student2, TOKEN, params(fix.resA, day, "09:00", "10:01"));
        ResponseCapture right = ReservationTestSupport.post(
                "/create", fix.student2, TOKEN, params(fix.resA, day, "10:59", "12:00"));
        try (Connection v = DatabaseConnection.getConnection()) {
            int rr = ReservationTestSupport.countRowsForResource(v, "reservations", fix.resA);
            int hr = ReservationTestSupport.countRowsForResource(v, "history", fix.resA);
            System.out.printf("[R12-BVA-05] left=%d right=%d r=%d h=%d%n", left.status, right.status, rr, hr);
            assertEquals(400, left.status);
            assertEquals(400, right.status);
            assertEquals(1, rr);
            assertEquals(0, hr);
        }
    }

    @Test // R12-BVA-06
    public void bva06_allDayExactBoundariesAccepted() throws Exception {
        ResponseCapture r = ReservationTestSupport.post(
                "/create", fix.student1, TOKEN, params(fix.resAllDay, day, "00:00", "23:59"));
        try (Connection v = DatabaseConnection.getConnection()) {
            int rr = ReservationTestSupport.countRowsForResource(v, "reservations", fix.resAllDay);
            System.out.printf("[R12-BVA-06] HTTP=%d r=%d%n", r.status, rr);
            assertEquals(302, r.status);
            assertEquals(1, rr);
        }
    }
}