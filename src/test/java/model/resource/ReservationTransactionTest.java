/*
 * Omar - R11
 * Checks that a reservation and its first history entry are saved together.
 * Covers role-specific purposes, form tokens, trimmed notes and
 * rollback when the history insert fails.
 */
package model.resource;

import static org.junit.Assert.*;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import model.DatabaseConnection;
import model.resource.ReservationTestSupport.Fixture;
import model.resource.ReservationTestSupport.ResponseCapture;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

/** R11: Record a request and its first history event atomically (via ReservationServlet). */
public class ReservationTransactionTest {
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

    private Map<String, String> baseParams(String start, String end, String purpose, String notes) {
        Map<String, String> p = new HashMap<>();
        p.put("resourceId", String.valueOf(fix.resA));
        p.put("date", day.toString());
        p.put("start", start);
        p.put("end", end);
        p.put("token", TOKEN);
        if (purpose != null) p.put("purpose", purpose);
        if (notes != null) p.put("notes", notes);
        return p;
    }

    @Test // R11-EP-01 / R11-ST-01 / R11-ST-02
    public void ep01_studentOmittedPurposeEmptyNotes() throws Exception {
        ResponseCapture res = ReservationTestSupport.post(
                "/create", fix.student1, TOKEN, baseParams("10:00", "11:00", null, ""));

        try (Connection verify = DatabaseConnection.getConnection()) {
            int rCount = ReservationTestSupport.countRowsForResource(verify, "reservations", fix.resA);
            int hCount = ReservationTestSupport.countRowsForResource(verify, "history", fix.resA);
            String purpose = null, status = null, notes = null, oldStatus = "UNSET", newStatus = null;
            long actionBy = -1, resId = -1, histResId = -2;
            try (PreparedStatement ps = verify.prepareStatement(
                    "SELECT r.reservation_id, r.purpose, r.status, r.notes, "
                            + "h.reservation_id AS h_res_id, h.action_by, h.old_status, h.new_status "
                            + "FROM reservations r JOIN reservation_approval_history h "
                            + "ON h.reservation_id = r.reservation_id WHERE r.resource_id = ?")) {
                ps.setLong(1, fix.resA);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        resId = rs.getLong("reservation_id");
                        purpose = rs.getString("purpose");
                        status = rs.getString("status");
                        notes = rs.getString("notes");
                        histResId = rs.getLong("h_res_id");
                        actionBy = rs.getLong("action_by");
                        oldStatus = rs.getString("old_status");
                        newStatus = rs.getString("new_status");
                    }
                }
            }
            System.out.printf("[R11-EP-01] HTTP=%d, redirect=%s, resRows=%d, histRows=%d, purpose=%s, status=%s, notesLen=%d, linked=%b, actorMatch=%b, oldStatus=%s, newStatus=%s%n",
                    res.status, res.redirect, rCount, hCount, purpose, status,
                    notes == null ? -1 : notes.length(), resId == histResId,
                    actionBy == fix.student1.id(), oldStatus, newStatus);

            assertEquals(302, res.status);
            assertEquals(1, rCount);
            assertEquals(1, hCount);
            assertEquals("ACADEMIC", purpose);
            assertEquals("PENDING_APPROVAL", status);
            assertEquals("", notes);
            assertEquals(resId, histResId);
            assertEquals(fix.student1.id(), actionBy);
            assertNull(oldStatus);
            assertEquals("PENDING_APPROVAL", newStatus);
        }
    }

    @Test // R11-EP-02 / R11-BR-01
    public void ep02_studentSuppliedPurposeOverriddenAndNotesStripped() throws Exception {
        ResponseCapture res = ReservationTestSupport.post(
                "/create", fix.student1, TOKEN, baseParams("10:00", "11:00", "RESEARCH", "  lab work  "));

        try (Connection verify = DatabaseConnection.getConnection()) {
            String purpose = null, notes = null;
            try (PreparedStatement ps = verify.prepareStatement(
                    "SELECT purpose, notes FROM reservations WHERE resource_id = ?")) {
                ps.setLong(1, fix.resA);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) { purpose = rs.getString(1); notes = rs.getString(2); }
                }
            }
            System.out.printf("[R11-EP-02] HTTP=%d, purpose=%s, notes='%s', histRows=%d%n",
                    res.status, purpose, notes,
                    ReservationTestSupport.countRowsForResource(verify, "history", fix.resA));

            assertEquals(302, res.status);
            assertEquals("ACADEMIC", purpose);
            assertEquals("lab work", notes);
            assertEquals(1, ReservationTestSupport.countRowsForResource(verify, "history", fix.resA));
        }
    }

    @Test // R11-EP-03 / R11-BR-01
    public void ep03_facultyResearchAccepted() throws Exception {
        ResponseCapture res = ReservationTestSupport.post(
                "/create", fix.faculty, TOKEN, baseParams("10:00", "11:00", "RESEARCH", "exp 1"));

        try (Connection verify = DatabaseConnection.getConnection()) {
            int rCount = ReservationTestSupport.countRowsForResource(verify, "reservations", fix.resA);
            int hCount = ReservationTestSupport.countRowsForResource(verify, "history", fix.resA);
            System.out.printf("[R11-EP-03] HTTP=%d, resRows=%d, histRows=%d%n", res.status, rCount, hCount);
            assertEquals(302, res.status);
            assertEquals(1, rCount);
            assertEquals(1, hCount);
        }
    }

    @Test // R11-EP-04 / R11-BR-01
    public void ep04_facultyTeachingAccepted() throws Exception {
        ResponseCapture res = ReservationTestSupport.post(
                "/create", fix.faculty, TOKEN, baseParams("10:00", "11:00", "TEACHING", ""));

        try (Connection verify = DatabaseConnection.getConnection()) {
            int rCount = ReservationTestSupport.countRowsForResource(verify, "reservations", fix.resA);
            int hCount = ReservationTestSupport.countRowsForResource(verify, "history", fix.resA);
            System.out.printf("[R11-EP-04] HTTP=%d, resRows=%d, histRows=%d%n", res.status, rCount, hCount);
            assertEquals(302, res.status);
            assertEquals(1, rCount);
            assertEquals(1, hCount);
        }
    }

    @Test // R11-EP-05 / R11-BR-01
    public void ep05_facultyMissingPurposeRejected() throws Exception {
        ResponseCapture res = ReservationTestSupport.post(
                "/create", fix.faculty, TOKEN, baseParams("10:00", "11:00", null, "demo"));

        try (Connection verify = DatabaseConnection.getConnection()) {
            int rCount = ReservationTestSupport.countRowsForResource(verify, "reservations", fix.resA);
            int hCount = ReservationTestSupport.countRowsForResource(verify, "history", fix.resA);
            System.out.printf("[R11-EP-05] HTTP=%d, err='%s', resRows=%d, histRows=%d%n",
                    res.status, res.errorMessage, rCount, hCount);
            assertEquals(400, res.status);
            assertEquals(0, rCount);
            assertEquals(0, hCount);
        }
    }

    @Test // R11-EP-06 / R11-BR-01
    public void ep06_facultyUnsupportedAcademicPurposeRejected() throws Exception {
        ResponseCapture res = ReservationTestSupport.post(
                "/create", fix.faculty, TOKEN, baseParams("10:00", "11:00", "ACADEMIC", "demo"));

        try (Connection verify = DatabaseConnection.getConnection()) {
            int rCount = ReservationTestSupport.countRowsForResource(verify, "reservations", fix.resA);
            int hCount = ReservationTestSupport.countRowsForResource(verify, "history", fix.resA);
            System.out.printf("[R11-EP-06] HTTP=%d, err='%s', resRows=%d, histRows=%d%n",
                    res.status, res.errorMessage, rCount, hCount);
            assertEquals(400, res.status);
            assertEquals(0, rCount);
            assertEquals(0, hCount);
        }
    }

    @Test // R11-EP-07 / R11-BR-02
    public void ep07_administratorAsRequesterRejected() throws Exception {
        ResponseCapture sysRes = ReservationTestSupport.post(
                "/create", fix.sysAdmin, TOKEN, baseParams("10:00", "11:00", "ACADEMIC", ""));
        ResponseCapture labRes = ReservationTestSupport.post(
                "/create", fix.labAdminA, TOKEN, baseParams("10:00", "11:00", "ACADEMIC", ""));

        try (Connection verify = DatabaseConnection.getConnection()) {
            int rCount = ReservationTestSupport.countRowsForResource(verify, "reservations", fix.resA);
            int hCount = ReservationTestSupport.countRowsForResource(verify, "history", fix.resA);
            System.out.printf("[R11-EP-07] sysAdminHTTP=%d, labAdminHTTP=%d, resRows=%d, histRows=%d%n",
                    sysRes.status, labRes.status, rCount, hCount);
            assertEquals(403, sysRes.status);
            assertEquals(403, labRes.status);
            assertEquals(0, rCount);
            assertEquals(0, hCount);
        }
    }

    @Test // R11-EP-08 / R11-BR-03
    public void ep08_overlongNotesRejected() throws Exception {
        ResponseCapture res = ReservationTestSupport.post(
                "/create", fix.student1, TOKEN, baseParams("10:00", "11:00", null, "a".repeat(505)));

        try (Connection verify = DatabaseConnection.getConnection()) {
            int rCount = ReservationTestSupport.countRowsForResource(verify, "reservations", fix.resA);
            int hCount = ReservationTestSupport.countRowsForResource(verify, "history", fix.resA);
            System.out.printf("[R11-EP-08] HTTP=%d, err='%s', resRows=%d, histRows=%d%n",
                    res.status, res.errorMessage, rCount, hCount);
            assertEquals(400, res.status);
            assertEquals(0, rCount);
            assertEquals(0, hCount);
        }
    }

    @Test // R11-EP-09 / R11-BR-04
    public void ep09_invalidOrMismatchedTokenRejected() throws Exception {
        Map<String, String> badParams = baseParams("10:00", "11:00", null, "");
        badParams.put("token", "wrong-token");
        ResponseCapture badRes = ReservationTestSupport.post("/create", fix.student1, TOKEN, badParams);

        Map<String, String> missingParams = baseParams("10:00", "11:00", null, "");
        missingParams.remove("token");
        ResponseCapture missingRes = ReservationTestSupport.post("/create", fix.student1, TOKEN, missingParams);

        try (Connection verify = DatabaseConnection.getConnection()) {
            int rCount = ReservationTestSupport.countRowsForResource(verify, "reservations", fix.resA);
            int hCount = ReservationTestSupport.countRowsForResource(verify, "history", fix.resA);
            System.out.printf("[R11-EP-09] mismatchHTTP=%d, missingHTTP=%d, resRows=%d, histRows=%d%n",
                    badRes.status, missingRes.status, rCount, hCount);
            assertEquals(403, badRes.status);
            assertEquals(403, missingRes.status);
            assertEquals(0, rCount);
            assertEquals(0, hCount);
        }
    }

    @Test // R11-EP-10 / R11-ST-03 / R11-BR-05
    public void ep10_failedHistoryInsertRollsBackReservation() throws Exception {
        ReservationTestSupport.installHistoryFailureTrigger(fix.student1.id());
        ResponseCapture res;
        try {
            res = ReservationTestSupport.post(
                    "/create", fix.student1, TOKEN, baseParams("10:00", "11:00", null, "rollback test"));
        } finally {
            ReservationTestSupport.dropHistoryFailureTrigger();
        }

        try (Connection verify = DatabaseConnection.getConnection()) {
            int rCount = ReservationTestSupport.countRowsForResource(verify, "reservations", fix.resA);
            int hCount = ReservationTestSupport.countRowsForResource(verify, "history", fix.resA);
            System.out.printf("[R11-EP-10] HTTP=%d, err='%s', resRows=%d, histRows=%d, logged='%s'%n",
                    res.status, res.errorMessage, rCount, hCount, res.loggedMessage);
            assertEquals(503, res.status);
            assertEquals(0, rCount);
            assertEquals(0, hCount);
        }
    }

    @Test // R11-BVA-01 / R11-BR-03
    public void bva01_notes500AfterStripAccepted() throws Exception {
        String padded500 = "   " + "a".repeat(500) + "   ";
        ResponseCapture res = ReservationTestSupport.post(
                "/create", fix.student1, TOKEN, baseParams("10:00", "11:00", null, padded500));

        try (Connection verify = DatabaseConnection.getConnection()) {
            int storedLen = -1;
            try (PreparedStatement ps = verify.prepareStatement(
                    "SELECT CHAR_LENGTH(notes) FROM reservations WHERE resource_id = ?")) {
                ps.setLong(1, fix.resA);
                try (ResultSet rs = ps.executeQuery()) { if (rs.next()) storedLen = rs.getInt(1); }
            }
            System.out.printf("[R11-BVA-01] HTTP=%d, storedNotesLen=%d%n", res.status, storedLen);
            assertEquals(302, res.status);
            assertEquals(500, storedLen);
        }
    }

    @Test // R11-BVA-02 / R11-BR-03
    public void bva02_notes501AfterStripRejected() throws Exception {
        ResponseCapture res = ReservationTestSupport.post(
                "/create", fix.student1, TOKEN, baseParams("10:00", "11:00", null, "a".repeat(501)));

        try (Connection verify = DatabaseConnection.getConnection()) {
            int rCount = ReservationTestSupport.countRowsForResource(verify, "reservations", fix.resA);
            System.out.printf("[R11-BVA-02] HTTP=%d, err='%s', resRows=%d%n",
                    res.status, res.errorMessage, rCount);
            assertEquals(400, res.status);
            assertEquals(0, rCount);
        }
    }

    @Test // R11-BVA-03 / R11-BR-03
    public void bva03_whitespaceOnlyNotesStrippedToEmptyAccepted() throws Exception {
        ResponseCapture res = ReservationTestSupport.post(
                "/create", fix.student1, TOKEN, baseParams("10:00", "11:00", null, "   "));

        try (Connection verify = DatabaseConnection.getConnection()) {
            String notes = null;
            try (PreparedStatement ps = verify.prepareStatement(
                    "SELECT notes FROM reservations WHERE resource_id = ?")) {
                ps.setLong(1, fix.resA);
                try (ResultSet rs = ps.executeQuery()) { if (rs.next()) notes = rs.getString(1); }
            }
            System.out.printf("[R11-BVA-03] HTTP=%d, storedNotesLen=%d%n",
                    res.status, notes == null ? -1 : notes.length());
            assertEquals(302, res.status);
            assertEquals("", notes);
        }
    }

    @Test // R11-ST-01 (alternate form parameter names)
    public void st01_alternateFormParameterNamesAccepted() throws Exception {
        Map<String, String> p = new HashMap<>();
        p.put("resourceId", String.valueOf(fix.resA));
        p.put("reservationDate", day.toString());
        p.put("startTime", "10:00");
        p.put("endTime", "11:00");
        p.put("token", TOKEN);
        ResponseCapture res = ReservationTestSupport.post("/create", fix.student1, TOKEN, p);

        try (Connection verify = DatabaseConnection.getConnection()) {
            int rCount = ReservationTestSupport.countRowsForResource(verify, "reservations", fix.resA);
            int hCount = ReservationTestSupport.countRowsForResource(verify, "history", fix.resA);
            System.out.printf("[R11-ST-01-ALT] HTTP=%d, resRows=%d, histRows=%d%n", res.status, rCount, hCount);
            assertEquals(302, res.status);
            assertEquals(1, rCount);
            assertEquals(1, hCount);
        }
    }
}