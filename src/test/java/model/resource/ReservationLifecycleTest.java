/*
 * Omar - R14
 * Checks approval, rejection, cancellation and completion of bookings.
 * Verifies permissions, status and history changes, rejection reason
 * lengths and the time limits for cancellation and completion.
 */
package model.resource;

import static org.junit.Assert.*;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.Map;
import model.DatabaseConnection;
import model.resource.ReservationTestSupport.Fixture;
import model.resource.ReservationTestSupport.ResponseCapture;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

/** R14: Reservation lifecycle transitions, authorization, and 2-BVA boundaries. */
public class ReservationLifecycleTest {
    private static final String TOKEN = "s3-valid-token";
    private static Fixture fix;
    private static LocalDate day;
    private static LocalDate pastDay;

    @BeforeClass
    public static void setupFixture() throws Exception {
        fix = Fixture.create();
        day = LocalDate.now().plusDays(7);
        pastDay = LocalDate.now().minusDays(1);
    }

    @AfterClass
    public static void cleanupFixture() {
        if (fix != null) fix.cleanup();
    }

    @Before
    public void resetBookings() throws Exception {
        fix.clearBookings();
    }

    private Map<String, String> actionParams(long bookingId, Long resourceId, String reason) {
        Map<String, String> p = new HashMap<>();
        p.put("id", String.valueOf(bookingId));
        if (resourceId != null) p.put("resourceId", String.valueOf(resourceId));
        p.put("token", TOKEN);
        if (reason != null) p.put("reason", reason);
        return p;
    }

    private String statusOf(Connection c, long bookingId) throws Exception {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT status FROM reservations WHERE reservation_id=?")) {
            ps.setLong(1, bookingId);
            try (ResultSet rs = ps.executeQuery()) { return rs.next() ? rs.getString(1) : null; }
        }
    }

    private int rejectionReasonLen(Connection c, long bookingId) throws Exception {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT CHAR_LENGTH(rejection_reason) FROM reservations WHERE reservation_id=?")) {
            ps.setLong(1, bookingId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next() || rs.getObject(1) == null) return -1;
                return rs.getInt(1);
            }
        }
    }

    private LocalDateTime stableNowMinute() throws InterruptedException {
        if (LocalDateTime.now().getSecond() >= 55) Thread.sleep(6000);
        return LocalDateTime.now().withSecond(0).withNano(0);
    }

    @Test // R14-EP-01 / ST-01
    public void ep01_labAdminApprovesPendingInOwnDept() throws Exception {
        long id = fix.insertReservation(fix.student1.id(), fix.resA, day,
                LocalTime.of(10, 0), LocalTime.of(11, 0), "ACADEMIC", "PENDING_APPROVAL");
        ResponseCapture r = ReservationTestSupport.post(
                "/approve", fix.labAdminA, TOKEN, actionParams(id, fix.resA, "ok"));
        try (Connection v = DatabaseConnection.getConnection()) {
            String st = statusOf(v, id);
            int reasonLen = rejectionReasonLen(v, id);
            int hr = ReservationTestSupport.countRowsForResource(v, "history", fix.resA);
            System.out.printf("[R14-EP-01] HTTP=%d status=%s reasonLen=%d h=%d%n", r.status, st, reasonLen, hr);
            assertEquals(302, r.status);
            assertEquals("APPROVED", st);
            assertEquals(-1, reasonLen);
            assertEquals(1, hr);
        }
    }

    @Test // R14-EP-02 / BR-01
    public void ep02_labAdminRejectsPendingWithReason() throws Exception {
        long id = fix.insertReservation(fix.student1.id(), fix.resA, day,
                LocalTime.of(10, 0), LocalTime.of(11, 0), "ACADEMIC", "PENDING_APPROVAL");
        ResponseCapture r = ReservationTestSupport.post(
                "/reject", fix.labAdminA, TOKEN, actionParams(id, fix.resA, "Lab closed for exam"));
        try (Connection v = DatabaseConnection.getConnection()) {
            String st = statusOf(v, id);
            int hr = ReservationTestSupport.countRowsForResource(v, "history", fix.resA);
            System.out.printf("[R14-EP-02] HTTP=%d status=%s h=%d%n", r.status, st, hr);
            assertEquals(302, r.status);
            assertEquals("REJECTED", st);
            assertEquals(1, hr);
        }
    }

    @Test // R14-EP-03 / BR-02
    public void ep03_ownerCancelsPending() throws Exception {
        long id = fix.insertReservation(fix.student1.id(), fix.resA, day,
                LocalTime.of(10, 0), LocalTime.of(11, 0), "ACADEMIC", "PENDING_APPROVAL");
        ResponseCapture r = ReservationTestSupport.post(
                "/cancel", fix.student1, TOKEN, actionParams(id, null, "No longer needed"));
        try (Connection v = DatabaseConnection.getConnection()) {
            String st = statusOf(v, id);
            int hr = ReservationTestSupport.countRowsForResource(v, "history", fix.resA);
            System.out.printf("[R14-EP-03] HTTP=%d status=%s h=%d%n", r.status, st, hr);
            assertEquals(302, r.status);
            assertEquals("CANCELLED", st);
            assertEquals(1, hr);
        }
    }

    @Test // R14-EP-04 / BR-02
    public void ep04_otherStudentCannotCancel() throws Exception {
        long id = fix.insertReservation(fix.student1.id(), fix.resA, day,
                LocalTime.of(10, 0), LocalTime.of(11, 0), "ACADEMIC", "PENDING_APPROVAL");
        ResponseCapture r = ReservationTestSupport.post(
                "/cancel", fix.student2, TOKEN, actionParams(id, fix.resA, ""));
        try (Connection v = DatabaseConnection.getConnection()) {
            String st = statusOf(v, id);
            System.out.printf("[R14-EP-04] HTTP=%d status=%s%n", r.status, st);
            assertEquals(403, r.status);
            assertEquals("PENDING_APPROVAL", st);
        }
    }

    @Test // R14-EP-05 / BR-03
    public void ep05_studentCannotApproveOrReject() throws Exception {
        long id = fix.insertReservation(fix.student1.id(), fix.resA, day,
                LocalTime.of(10, 0), LocalTime.of(11, 0), "ACADEMIC", "PENDING_APPROVAL");
        ResponseCapture app = ReservationTestSupport.post(
                "/approve", fix.student1, TOKEN, actionParams(id, fix.resA, ""));
        ResponseCapture rej = ReservationTestSupport.post(
                "/reject", fix.student1, TOKEN, actionParams(id, fix.resA, "no"));
        try (Connection v = DatabaseConnection.getConnection()) {
            String st = statusOf(v, id);
            System.out.printf("[R14-EP-05] approve=%d reject=%d status=%s%n", app.status, rej.status, st);
            assertEquals(403, app.status);
            assertEquals(403, rej.status);
            assertEquals("PENDING_APPROVAL", st);
        }
    }

    @Test // R14-EP-06 / BR-03
    public void ep06_labAdminOtherDeptForbidden() throws Exception {
        long id = fix.insertReservation(fix.student1.id(), fix.resA, day,
                LocalTime.of(10, 0), LocalTime.of(11, 0), "ACADEMIC", "PENDING_APPROVAL");
        ResponseCapture r = ReservationTestSupport.post(
                "/approve", fix.labAdminB, TOKEN, actionParams(id, fix.resA, ""));
        try (Connection v = DatabaseConnection.getConnection()) {
            String st = statusOf(v, id);
            System.out.printf("[R14-EP-06] HTTP=%d status=%s%n", r.status, st);
            assertEquals(403, r.status);
            assertEquals("PENDING_APPROVAL", st);
        }
    }

    @Test // R14-EP-07 / ST-02 (past-ended APPROVED booking can be completed)
    public void ep07_sysAdminCompletesEndedApproved() throws Exception {
        long id = fix.insertReservation(fix.student1.id(), fix.resA, pastDay,
                LocalTime.of(10, 0), LocalTime.of(11, 0), "ACADEMIC", "APPROVED");
        ResponseCapture r = ReservationTestSupport.post(
                "/complete", fix.sysAdmin, TOKEN, actionParams(id, fix.resA, "done"));
        try (Connection v = DatabaseConnection.getConnection()) {
            String st = statusOf(v, id);
            int hr = ReservationTestSupport.countRowsForResource(v, "history", fix.resA);
            System.out.printf("[R14-EP-07] HTTP=%d status=%s h=%d%n", r.status, st, hr);
            assertEquals(302, r.status);
            assertEquals("COMPLETED", st);
            assertEquals(1, hr);
        }
    }

    @Test // R14-EP-08 / BR-04
    public void ep08_invalidTransitionCompletePendingRejected() throws Exception {
        long id = fix.insertReservation(fix.student1.id(), fix.resA, day,
                LocalTime.of(10, 0), LocalTime.of(11, 0), "ACADEMIC", "PENDING_APPROVAL");
        ResponseCapture r = ReservationTestSupport.post(
                "/complete", fix.sysAdmin, TOKEN, actionParams(id, fix.resA, ""));
        try (Connection v = DatabaseConnection.getConnection()) {
            String st = statusOf(v, id);
            System.out.printf("[R14-EP-08] HTTP=%d status=%s err=%s%n", r.status, st, r.errorMessage);
            assertEquals(400, r.status);
            assertEquals("PENDING_APPROVAL", st);
        }
    }

    @Test // R14-BVA-01 (reject reason blank / 0 chars after strip)
    public void bva01_rejectBlankReasonRejected() throws Exception {
        long id = fix.insertReservation(fix.student1.id(), fix.resA, day,
                LocalTime.of(10, 0), LocalTime.of(11, 0), "ACADEMIC", "PENDING_APPROVAL");
        ResponseCapture r = ReservationTestSupport.post(
                "/reject", fix.labAdminA, TOKEN, actionParams(id, fix.resA, "   "));
        try (Connection v = DatabaseConnection.getConnection()) {
            String st = statusOf(v, id);
            int hr = ReservationTestSupport.countRowsForResource(v, "history", fix.resA);
            System.out.printf("[R14-BVA-01] HTTP=%d status=%s h=%d err=%s%n", r.status, st, hr, r.errorMessage);
            assertEquals(400, r.status);
            assertEquals("Give a reason for declining (1 to 500 characters).", r.errorMessage);
            assertEquals("PENDING_APPROVAL", st);
            assertEquals(0, hr);
        }
    }

    @Test // R14-BVA-02 (reject reason 1 char)
    public void bva02_rejectOneCharReasonAccepted() throws Exception {
        long id = fix.insertReservation(fix.student1.id(), fix.resA, day,
                LocalTime.of(10, 0), LocalTime.of(11, 0), "ACADEMIC", "PENDING_APPROVAL");
        ResponseCapture r = ReservationTestSupport.post(
                "/reject", fix.labAdminA, TOKEN, actionParams(id, fix.resA, "x"));
        try (Connection v = DatabaseConnection.getConnection()) {
            String st = statusOf(v, id);
            int len = rejectionReasonLen(v, id);
            int hr = ReservationTestSupport.countRowsForResource(v, "history", fix.resA);
            System.out.printf("[R14-BVA-02] HTTP=%d status=%s len=%d h=%d%n", r.status, st, len, hr);
            assertEquals(302, r.status);
            assertEquals("REJECTED", st);
            assertEquals(1, len);
            assertEquals(1, hr);
        }
    }

    @Test // R14-BVA-03 (reject reason 500 chars surrounded by spaces)
    public void bva03_reject500CharTrimmedReasonAccepted() throws Exception {
        long id = fix.insertReservation(fix.student1.id(), fix.resA, day,
                LocalTime.of(10, 0), LocalTime.of(11, 0), "ACADEMIC", "PENDING_APPROVAL");
        String reason = "  " + "r".repeat(500) + "  ";
        ResponseCapture r = ReservationTestSupport.post(
                "/reject", fix.labAdminA, TOKEN, actionParams(id, fix.resA, reason));
        try (Connection v = DatabaseConnection.getConnection()) {
            String st = statusOf(v, id);
            int len = rejectionReasonLen(v, id);
            int hr = ReservationTestSupport.countRowsForResource(v, "history", fix.resA);
            System.out.printf("[R14-BVA-03] HTTP=%d status=%s len=%d h=%d%n", r.status, st, len, hr);
            assertEquals(302, r.status);
            assertEquals("REJECTED", st);
            assertEquals(500, len);
            assertEquals(1, hr);
        }
    }

    @Test // R14-BVA-04 (reject reason 501 chars)
    public void bva04_reject501CharReasonRejected() throws Exception {
        long id = fix.insertReservation(fix.student1.id(), fix.resA, day,
                LocalTime.of(10, 0), LocalTime.of(11, 0), "ACADEMIC", "PENDING_APPROVAL");
        ResponseCapture r = ReservationTestSupport.post(
                "/reject", fix.labAdminA, TOKEN, actionParams(id, fix.resA, "r".repeat(501)));
        try (Connection v = DatabaseConnection.getConnection()) {
            String st = statusOf(v, id);
            int hr = ReservationTestSupport.countRowsForResource(v, "history", fix.resA);
            System.out.printf("[R14-BVA-04] HTTP=%d status=%s h=%d err=%s%n", r.status, st, hr, r.errorMessage);
            assertEquals(400, r.status);
            assertEquals("Give a reason for declining (1 to 500 characters).", r.errorMessage);
            assertEquals("PENDING_APPROVAL", st);
            assertEquals(0, hr);
        }
    }

    @Test // R14-BVA-05 (complete boundary: end == current minute <= now)
    public void bva05_completeAtCurrentMinuteAccepted() throws Exception {
        LocalDateTime nowMin = LocalDateTime.now().withSecond(0).withNano(0);
        LocalDateTime endAt = (nowMin.getHour() == 0 && nowMin.getMinute() == 0)
                ? nowMin.minusMinutes(1) : nowMin;
        LocalDateTime startAt = endAt.minusMinutes(1);
        long id = fix.insertReservation(fix.student1.id(), fix.resA, endAt.toLocalDate(),
                startAt.toLocalTime(), endAt.toLocalTime(), "ACADEMIC", "APPROVED");
        ResponseCapture r = ReservationTestSupport.post(
                "/complete", fix.sysAdmin, TOKEN, actionParams(id, fix.resA, ""));
        try (Connection v = DatabaseConnection.getConnection()) {
            String st = statusOf(v, id);
            int hr = ReservationTestSupport.countRowsForResource(v, "history", fix.resA);
            System.out.printf("[R14-BVA-05] HTTP=%d status=%s h=%d%n", r.status, st, hr);
            assertEquals(302, r.status);
            assertEquals("COMPLETED", st);
            assertEquals(1, hr);
        }
    }

    @Test // R14-BVA-06 (complete boundary: end == current minute + 1 min > now)
    public void bva06_completeOneMinuteAfterNowRejected() throws Exception {
        LocalDateTime nowMin = stableNowMinute();
        LocalDateTime startAt = nowMin;
        LocalDateTime endAt = nowMin.plusMinutes(1);
        if (!startAt.toLocalDate().equals(endAt.toLocalDate())) {
            startAt = endAt;
            endAt = endAt.plusMinutes(1);
        }
        long id = fix.insertReservation(fix.student1.id(), fix.resA, endAt.toLocalDate(),
                startAt.toLocalTime(), endAt.toLocalTime(), "ACADEMIC", "APPROVED");
        ResponseCapture r = ReservationTestSupport.post(
                "/complete", fix.sysAdmin, TOKEN, actionParams(id, fix.resA, ""));
        try (Connection v = DatabaseConnection.getConnection()) {
            String st = statusOf(v, id);
            int hr = ReservationTestSupport.countRowsForResource(v, "history", fix.resA);
            System.out.printf("[R14-BVA-06] HTTP=%d status=%s h=%d err=%s%n", r.status, st, hr, r.errorMessage);
            assertEquals(400, r.status);
            assertEquals("This action is no longer available. Refresh the reservations list.", r.errorMessage);
            assertEquals("APPROVED", st);
            assertEquals(0, hr);
        }
    }

    @Test // R14-BVA-07 (student cancel boundary: start <= now rejected)
    public void bva07_studentCancelAtCurrentMinuteRejected() throws Exception {
        LocalDateTime nowMin = LocalDateTime.now().withSecond(0).withNano(0);
        LocalDateTime startAt = (nowMin.getHour() == 23 && nowMin.getMinute() == 59)
                ? nowMin.minusMinutes(1) : nowMin;
        LocalDateTime endAt = startAt.plusMinutes(1);
        long id = fix.insertReservation(fix.student1.id(), fix.resA, startAt.toLocalDate(),
                startAt.toLocalTime(), endAt.toLocalTime(), "ACADEMIC", "PENDING_APPROVAL");
        ResponseCapture r = ReservationTestSupport.post(
                "/cancel", fix.student1, TOKEN, actionParams(id, fix.resA, ""));
        try (Connection v = DatabaseConnection.getConnection()) {
            String st = statusOf(v, id);
            int hr = ReservationTestSupport.countRowsForResource(v, "history", fix.resA);
            System.out.printf("[R14-BVA-07] HTTP=%d status=%s h=%d err=%s%n", r.status, st, hr, r.errorMessage);
            assertEquals(400, r.status);
            assertEquals("This action is no longer available. Refresh the reservations list.", r.errorMessage);
            assertEquals("PENDING_APPROVAL", st);
            assertEquals(0, hr);
        }
    }

    @Test // R14-BVA-08 (student cancel boundary: start == nowMin + 1 min accepted)
    public void bva08_studentCancelOneMinuteAfterNowAccepted() throws Exception {
        LocalDateTime nowMin = stableNowMinute();
        LocalDateTime startAt = nowMin.plusMinutes(1);
        LocalDateTime endAt = startAt.plusMinutes(1);
        if (!startAt.toLocalDate().equals(endAt.toLocalDate())) {
            startAt = endAt;
            endAt = endAt.plusMinutes(1);
        }
        long id = fix.insertReservation(fix.student1.id(), fix.resA, startAt.toLocalDate(),
                startAt.toLocalTime(), endAt.toLocalTime(), "ACADEMIC", "PENDING_APPROVAL");
        ResponseCapture r = ReservationTestSupport.post(
                "/cancel", fix.student1, TOKEN, actionParams(id, fix.resA, ""));
        try (Connection v = DatabaseConnection.getConnection()) {
            String st = statusOf(v, id);
            int hr = ReservationTestSupport.countRowsForResource(v, "history", fix.resA);
            System.out.printf("[R14-BVA-08] HTTP=%d status=%s h=%d%n", r.status, st, hr);
            assertEquals(302, r.status);
            assertEquals("CANCELLED", st);
            assertEquals(1, hr);
        }
    }

    @Test // R14-BVA-09 (manager can cancel started/past APPROVED booking)
    public void bva09_managerCanCancelStartedApproved() throws Exception {
        long id = fix.insertReservation(fix.student1.id(), fix.resA, pastDay,
                LocalTime.of(10, 0), LocalTime.of(11, 0), "ACADEMIC", "APPROVED");
        ResponseCapture r = ReservationTestSupport.post(
                "/cancel", fix.labAdminA, TOKEN, actionParams(id, fix.resA, ""));
        try (Connection v = DatabaseConnection.getConnection()) {
            String st = statusOf(v, id);
            int hr = ReservationTestSupport.countRowsForResource(v, "history", fix.resA);
            System.out.printf("[R14-BVA-09] HTTP=%d status=%s h=%d%n", r.status, st, hr);
            assertEquals(302, r.status);
            assertEquals("CANCELLED", st);
            assertEquals(1, hr);
        }
    }
}