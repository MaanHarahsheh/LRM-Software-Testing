/*
 * Manaf - R19
 * Checks how the servlet trims and validates rejection reasons.
 * Verifies reviewer permissions, reason length limits, slot release
 * and rollback when the history insert fails.
 */
package model.resource;

import model.S4Fixture;
import model.S4Web;
import org.junit.*;
import static org.junit.Assert.*;

/** R19: use the actual servlet for normalization. Reservations.change alone does not strip text. */
public class ReservationRejectionTest extends S4Fixture {
    @Before public void seed() throws Exception { pending(); }

    private S4Web.Reply submit(S4Web client, String field, String reason) throws Exception {
        return client.post("/reservation/reject", "id", "101", "resourceId", "1", field, reason);
    }

    private void reject(int reviewer, String field, String submitted, int code, String expected) throws Exception {
        assertFalse(free(1, "10:00", "11:00", null));
        var r = submit(login(reviewer), field, submitted);
        String result = verifyDecision(r, code, reviewer, code == 302 ? "REJECTED" : PENDING, expected);
        boolean released = free(1, "10:00", "11:00", null);
        assertEquals(code == 302, released);
        if (code == 302) {
            var owner = login(STUDENT);
            var list = owner.get("/reservation/list");
            var history = owner.get("/reservation/history");
            list.expect(200);
            history.expect(200);
            assertTrue(list.html().contains("Reason for declining &mdash; " + expected + "</p>"));
            assertTrue(history.html().contains("<td>" + expected + "</td>"));
        }
        String saved = scalar("SELECT CHAR_LENGTH(rejection_reason) FROM reservations WHERE reservation_id=101");
        observed(result + " / length=" + saved + " / free=" + released);
    }

    @Test public void r19_01_strippedReason() throws Exception {
        reject(LAB, "reason", "  Wrong day  ", 302, "Wrong day");
    }
    @Test public void r19_02_missing() throws Exception { reject(LAB, "reason", null, 400, null); }
    @Test public void r19_03_onlySpaces() throws Exception { reject(LAB, "reason", "  \t  ", 400, null); }
    @Test public void r19_04_minimum() throws Exception { reject(LAB, "reason", "X", 302, "X"); }
    @Test public void r19_05_maximum() throws Exception {
        reject(LAB, "reason", "X".repeat(500), 302, "X".repeat(500));
    }
    @Test public void r19_06_aboveMaximum() throws Exception {
        reject(LAB, "reason", "X".repeat(501), 400, null);
    }
    @Test public void r19_07_paddedAlternate() throws Exception {
        reject(SYSTEM, "rejectionReason", " " + "A".repeat(500) + " ", 302, "A".repeat(500));
    }
    @Test public void r19_08_unassigned() throws Exception { reject(OTHER, "reason", "Busy", 403, null); }
    @Test public void r19_09_studentReview() throws Exception { reject(STUDENT, "reason", "Busy", 403, null); }
    @Test public void r19_10_alreadyRejected() throws Exception {
        var manager = login(LAB);
        var first = submit(manager, "reason", "Busy");
        verifyDecision(first, 302, LAB, "REJECTED", "Busy");
        var retry = submit(manager, "reason", "Replacement");
        retry.expect(400);
        String result = verifyDecision(first, 302, LAB, "REJECTED", "Busy");
        observed("retry=" + retry.status() + " / first=" + result + " / Busy retained");
    }
    @Test public void r19_11_rollback() throws Exception {
        failHistoryInsert();
        try { reject(LAB, "reason", "Busy", 503, null); }
        finally { restoreInsert(); }
    }
}
