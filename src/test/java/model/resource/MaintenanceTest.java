/*
 * Manaf - R17
 * Checks how maintenance windows affect availability and booking requests.
 * Compares adjacent and overlapping intervals and verifies reservation
 * and history records when a request succeeds or rolls back.
 */
package model.resource;

import java.sql.Date;
import java.sql.Time;
import model.S4Fixture;
import org.junit.Test;
import static org.junit.Assert.*;

/** R17: isolate maintenance from reservation conflicts. All test times are minute-aligned. */
public class MaintenanceTest extends S4Fixture {
    private void request(int room, String from, String until, boolean expectedFree, int status) throws Exception {
        boolean actual = free(room, from, until, null);
        assertEquals(expectedFree, actual);
        var r = login(STUDENT).post("/reservation/create", "resourceId", String.valueOf(room),
                "date", day.toString(), "start", from, "end", until, "notes", "Practice");
        if (status == 302) r.redirect("/reservation/list");
        else r.expect(status);
        if (status == 400) assertTrue(r.html().contains("Resource unavailable for this interval."));
        String rows = scalar("SELECT COUNT(*) FROM reservations");
        String events = scalar("SELECT COUNT(*) FROM reservation_approval_history");
        assertEquals(status == 302 ? "1" : "0", rows);
        assertEquals(rows, events);
        if (status == 302) {
            assertEquals("1", scalar("""
                SELECT COUNT(*) FROM reservations b JOIN reservation_approval_history h
                ON h.reservation_id=b.reservation_id WHERE b.user_id=1 AND h.action_by=1
                AND b.resource_id=? AND b.reservation_date=? AND b.start_time=? AND b.end_time=?
                AND b.status='PENDING_APPROVAL' AND h.new_status=b.status AND h.old_status IS NULL
                """, room, day, from, until));
        }
        observed("free=" + actual + " / HTTP " + r.status() + " / rows=" + rows + " / events=" + events);
    }

    private void window(String from, String to, boolean free) throws Exception {
        maintenance(1, "10:00", "11:00");
        request(1, from, to, free, free ? 302 : 400);
    }

    @Test public void r17_01_noWindow() throws Exception { request(1, "10:00", "11:00", true, 302); }
    @Test public void r17_02_otherRoom() throws Exception {
        maintenance(4, "10:00", "11:00");
        request(1, "10:00", "11:00", true, 302);
    }
    @Test public void r17_03_touchStart() throws Exception { window("09:00", "10:00", true); }
    @Test public void r17_04_overlapStart() throws Exception { window("09:00", "10:01", false); }
    @Test public void r17_05_overlapEnd() throws Exception { window("10:59", "12:00", false); }
    @Test public void r17_06_touchEnd() throws Exception { window("11:00", "12:00", true); }
    @Test public void r17_07_inside() throws Exception { window("10:10", "10:50", false); }
    @Test public void r17_08_surround() throws Exception { window("09:00", "12:00", false); }
    @Test public void r17_09_equal() throws Exception { window("10:00", "11:00", false); }
    @Test public void r17_10_foreignScope() throws Exception { request(5, "10:00", "11:00", true, 403); }
    @Test public void r17_11_eventFailure() throws Exception {
        failHistoryInsert();
        try { request(1, "10:00", "11:00", true, 503); }
        finally { restoreInsert(); }
    }

    @Test public void r17_12_serviceGuards() throws Exception {
        Date d = Date.valueOf(day);
        Time a = Time.valueOf("10:00:00"), b = Time.valueOf("11:00:00");
        boolean[] answers = {
            service.isAvailable(db, 1, null, a, b, null),
            service.isAvailable(db, 1, d, null, b, null),
            service.isAvailable(db, 1, d, a, null, null),
            service.isAvailable(db, 1, d, a, a, null),
            service.isAvailable(db, 1, Date.valueOf(day.minusDays(3)), a, b, null)
        };
        assertArrayEquals(new boolean[5], answers);
        observed(java.util.Arrays.toString(answers));
    }
}
