/*
 * Manaf - R20
 * Compares reservation history from the DAO with the rendered page.
 * Checks visibility by role, resource filters, ordering of events with
 * equal timestamps, empty results and invalid requests.
 */
package model.reservation;

import DTO.ReservationHistoryDTO;
import java.util.*;
import java.util.regex.Pattern;
import model.S4Fixture;
import org.junit.*;
import static org.junit.Assert.*;

/** R20: compare independent expected IDs with both DAO results and the rendered JSP. */
public class ReservationHistoryTest extends S4Fixture {
    private static final Pattern FIRST_CELL = Pattern.compile("<tr>\\s*<td>([0-9]+)</td>");
    private static final String PATH = "/reservation/history";

    @Before public void events() throws Exception {
        booking(101, STUDENT, 1, "09:00", "10:00", "REJECTED");
        update("UPDATE reservations SET rejection_reason='Busy' WHERE reservation_id=101");
        booking(102, PEER, 1, "11:00", "12:00", PENDING);
        booking(103, STUDENT, 4, "12:00", "13:00", PENDING);
        booking(104, VISITOR, 5, "12:00", "13:00", PENDING);
        // ID 50 is deliberately older than the other events. IDs 20 and 30 tie on time.
        update("""
            INSERT INTO reservation_approval_history
              (history_id,reservation_id,action_by,old_status,new_status,comment,action_at) VALUES
            (50,101,1,NULL,'PENDING_APPROVAL',NULL,'2025-02-03 09:00:00'),
            (20,101,4,'PENDING_APPROVAL','REJECTED','Busy','2025-02-03 10:00:00'),
            (30,103,1,NULL,'PENDING_APPROVAL',NULL,'2025-02-03 10:00:00'),
            (40,102,2,NULL,'PENDING_APPROVAL',NULL,'2025-02-03 11:00:00'),
            (10,104,7,NULL,'PENDING_APPROVAL',NULL,'2025-02-03 12:00:00')
            """);
    }

    private void history(int viewer, Long filter, Integer... expected) throws Exception {
        var dao = new ReservationDAO(db, actor(viewer));
        var rows = dao.history(filter);
        assertEquals(List.of(expected), rows.stream().map(ReservationHistoryDTO::getHistoryId).toList());
        var r = login(viewer).get(PATH + (filter == null ? "" : "?resourceId=" + filter));
        r.expect(200);
        var ids = FIRST_CELL.matcher(r.html()).results().map(m -> Integer.valueOf(m.group(1))).toList();
        assertEquals(List.of(expected), ids);
        assertEquals(rows.isEmpty(), r.html().contains("No history records found."));
        String cells = r.html().replaceAll(">\\s+<", "><");
        for (var h : rows) {
            String row = "<tr><td>" + h.getHistoryId() + "</td><td>" + h.getReservationId()
                    + "</td><td>" + h.getActionBy() + "</td><td>" + Objects.toString(h.getOldStatus(), "-")
                    + "</td><td><strong>" + h.getNewStatus() + "</strong></td><td>"
                    + Objects.toString(h.getComment(), "-") + "</td><td>" + h.getActionAt() + "</td></tr>";
            assertTrue(row, cells.contains(row));
            if (h.getHistoryId() == 20) {
                assertEquals(101, h.getReservationId());
                assertEquals(LAB, h.getActionBy());
                assertEquals(PENDING, h.getOldStatus());
                assertEquals("REJECTED", h.getNewStatus());
                assertEquals("Busy", h.getComment());
                assertEquals("2025-02-03 10:00:00.0", h.getActionAt().toString());
            } else {
                assertNull(h.getComment());
                assertNull(h.getOldStatus());
                assertEquals(PENDING, h.getNewStatus());
            }
        }
        observed(r.status() + " / IDs " + ids);
    }

    @Test public void r20_01_ownerOrder() throws Exception { history(STUDENT, null, 30, 20, 50); }
    @Test public void r20_02_peer() throws Exception { history(PEER, null, 40); }
    @Test public void r20_03_filterOne() throws Exception { history(STUDENT, 1L, 20, 50); }
    @Test public void r20_04_managerScope() throws Exception { history(LAB, null, 40, 30, 20, 50); }
    @Test public void r20_05_managerFilter() throws Exception { history(LAB, 1L, 40, 20, 50); }
    @Test public void r20_06_unassigned() throws Exception { history(OTHER, 1L); }
    @Test public void r20_07_systemOrder() throws Exception { history(SYSTEM, null, 10, 40, 30, 20, 50); }
    @Test public void r20_08_missingRoom() throws Exception { history(STUDENT, 99L); }
    @Test public void r20_09_noEvents() throws Exception { history(FACULTY, null); }

    private void badId(String value) throws Exception {
        var r = login(STUDENT).get(PATH + "?resourceId=" + value);
        r.expect(400);
        assertTrue(r.html().contains("Select a valid record."));
        assertFalse(FIRST_CELL.matcher(r.html()).find());
        observed(r.status() + " / invalid ID");
    }
    @Test public void r20_10_zero() throws Exception { badId("0"); }
    @Test public void r20_11_text() throws Exception { badId("abc"); }
    @Test public void r20_12_sqlFailure() throws Exception {
        var client = login(STUDENT);
        try (var s = db.createStatement()) {
            s.execute("RENAME TABLE reservation_approval_history TO s4_history_offline");
            try {
                var r = client.get(PATH);
                r.expect(503);
                assertFalse(FIRST_CELL.matcher(r.html()).find());
                observed(r.status() + " / no data exposed");
            } finally {
                s.execute("RENAME TABLE s4_history_offline TO reservation_approval_history");
            }
        }
        assertEquals("5", scalar("SELECT COUNT(*) FROM reservation_approval_history"));
    }
}
