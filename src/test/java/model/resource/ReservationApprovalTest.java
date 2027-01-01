/*
 * Manaf - R18
 * Checks that approval revalidates the reviewer, requester and resource.
 * Covers changes in eligibility, maintenance, conflicting bookings,
 * review times and rollback if the history entry cannot be saved.
 */
package model.resource;

import java.time.*;
import java.time.temporal.ChronoUnit;
import model.S4Fixture;
import model.S4Web;
import org.junit.*;
import static org.junit.Assert.*;

/** R18: revalidate the pending request at review time. */
public class ReservationApprovalTest extends S4Fixture {
    @Before public void seed() throws Exception { pending(); }

    private S4Web.Reply approve(S4Web client, String room) throws Exception {
        return client.post("/reservation/approve", "id", "101", "resourceId", room);
    }

    private String check(S4Web.Reply reply, int reviewer, int code) throws Exception {
        return verifyDecision(reply, code, reviewer, code == 302 ? "APPROVED" : PENDING, null);
    }

    private void review(int user, int code) throws Exception {
        observed(check(approve(login(user), "1"), user, code));
    }

    @Test public void r18_01_selfExcluded() throws Exception {
        assertFalse(free(1, "10:00", "11:00", null));
        assertTrue(free(1, "10:00", "11:00", 101));
        review(LAB, 302);
    }
    @Test public void r18_02_systemLookup() throws Exception {
        observed(check(approve(login(SYSTEM), null), SYSTEM, 302));
    }
    @Test public void r18_03_unassigned() throws Exception { review(OTHER, 403); }
    @Test public void r18_04_requesterCannotApprove() throws Exception { review(STUDENT, 403); }
    @Test public void r18_05_wrongResourcePair() throws Exception {
        observed(check(approve(login(LAB), "4"), LAB, 403));
    }
    @Test public void r18_06_blocked() throws Exception {
        update("UPDATE users SET blocked=TRUE WHERE id=1");
        review(LAB, 400);
    }
    @Test public void r18_07_moved() throws Exception {
        update("UPDATE users SET department_id=2 WHERE id=1");
        review(LAB, 400);
    }
    @Test public void r18_08_lostRole() throws Exception {
        update("UPDATE users SET role=? WHERE id=1", Catalog.LAB_ADMIN);
        review(LAB, 400);
    }
    @Test public void r18_09_resourceUnavailable() throws Exception {
        update("UPDATE resources SET status='Unavailable' WHERE id=1");
        review(LAB, 400);
    }
    @Test public void r18_10_newMaintenance() throws Exception {
        maintenance(1, "10:15", "10:45");
        review(LAB, 400);
    }

    private void competing(String end, int code) throws Exception {
        booking(102, PEER, 1, "09:00", end, "APPROVED");
        review(LAB, code);
        assertEquals("APPROVED", scalar("SELECT status FROM reservations WHERE reservation_id=102"));
    }
    @Test public void r18_11_oneMinuteConflict() throws Exception { competing("10:01", 400); }
    @Test public void r18_12_touchingReservation() throws Exception { competing("10:00", 302); }

    private void clockEdge(int offset, int code) throws Exception {
        var manager = login(LAB);
        update("UPDATE resources SET opens_at='00:00',closes_at='23:59' WHERE id=1");
        // Keep both endpoints on one day, and allow the server time to handle the POST.
        LocalDateTime now = LocalDateTime.now();
        if (now.getHour() == 23 && now.getMinute() >= 57)
            Thread.sleep(Duration.between(now, now.toLocalDate().plusDays(1).atStartOfDay()).toMillis() + 150);
        now = LocalDateTime.now();
        if (now.getSecond() >= 50) Thread.sleep((60L - now.getSecond()) * 1000);
        LocalDateTime current = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES);
        LocalDateTime start = current.plusMinutes(offset);
        update("UPDATE reservations SET reservation_date=?,start_time=?,end_time=? WHERE reservation_id=101",
                start.toLocalDate(), start.toLocalTime(), start.plusMinutes(1).toLocalTime());
        var result = approve(manager, "1");
        assertEquals("Clock crossed a minute during review", current,
                LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES));
        observed(check(result, LAB, code) + " / review=" + current + " start=" + start.toLocalTime());
    }
    @Test public void r18_13_currentMinute() throws Exception { clockEdge(0, 400); }
    @Test public void r18_14_nextMinute() throws Exception { clockEdge(1, 302); }
    @Test public void r18_15_alreadyApproved() throws Exception {
        var manager = login(LAB);
        var first = approve(manager, "1");
        check(first, LAB, 302);
        var second = approve(manager, "1");
        second.expect(400);
        observed("retry=" + second.status() + " / first=" + check(first, LAB, 302));
    }
    @Test public void r18_16_rollback() throws Exception {
        failHistoryInsert();
        try { review(LAB, 503); }
        finally { restoreInsert(); }
    }
    @Test public void r18_17_facultyRequester() throws Exception {
        update("UPDATE users SET role='Faculty Member' WHERE id=1");
        review(LAB, 302);
    }
}
