package model.resource;

import java.sql.*;
import java.time.*;
import java.util.*;
import model.User.Account;
import DTO.ReservationDTO;
import model.reservation.ReservationDAO;
import model.reservation.DefaultAvailabilityService;

/** Writes run in the caller's transaction. Always lock the resource before its reservations. */
public final class Reservations {
    private final Catalog catalog;
    private final Account actor;
    private final Connection db;

    public Reservations(Connection db, Account actor) {
        this.db = db;
        this.actor = actor;
        catalog = new Catalog(db, actor);
    }

    public List<ReservationDTO> list(Long resource) throws SQLException {
        return new ReservationDAO(db, actor).list(resource);
    }

    private void available(long resource, LocalDate day, LocalTime start, LocalTime end, long exclude)
            throws SQLException {
        catalog.lockForBooking(resource, day.atTime(start), day.atTime(end));
        if (day.getYear() > 9999 || start.getSecond() != 0 || end.getSecond() != 0
                || start.getNano() != 0 || end.getNano() != 0) {
            throw new IllegalArgumentException("Enter a valid date and times in hours and minutes.");
        }
        if (!day.atTime(start).isAfter(LocalDateTime.now())) {
            throw new IllegalArgumentException("Choose a start time in the future.");
        }
        if (DefaultAvailabilityService.hasReservationConflict(db, resource, day, start, end, exclude)) {
            throw new IllegalArgumentException("That time is already requested or booked. Choose another time.");
        }
    }

    public void request(long resource, LocalDate day, LocalTime start, LocalTime end,
                        String purpose, String notes) throws SQLException {
        if (!Set.of("Student","Faculty Member").contains(actor.role())) throw new SecurityException();
        catalog.checkAccount();
        if (purpose == null || !Set.of("ACADEMIC","RESEARCH","TEACHING").contains(purpose)
                || notes.length() > 500) {
            throw new IllegalArgumentException("Choose a purpose and limit notes to 500 characters.");
        }
        available(resource, day, start, end, 0);
        catalog.update("""
                INSERT INTO reservations(user_id,resource_id,reservation_date,start_time,end_time,purpose,notes)
                VALUES(?,?,?,?,?,?,?)
                """, actor.id(), resource, day, start, end, purpose, notes);
        catalog.update("""
                INSERT INTO reservation_approval_history(reservation_id,action_by,new_status)
                VALUES(LAST_INSERT_ID(),?,'PENDING_APPROVAL')
                """, actor.id());
    }

    public void change(long resource, long id, String action, String reason) throws SQLException {
        if (catalog.manager()) {
            catalog.lockManaged(resource);
        } else {
            if (!"cancel".equals(action)) throw new SecurityException();
            catalog.checkAccount();
            Catalog.lock(db, resource);
        }
        var rows = catalog.query("""
                SELECT user_id,reservation_date,start_time,end_time,status FROM reservations
                WHERE reservation_id=? AND resource_id=? FOR UPDATE
                """, id, resource);
        if (rows.isEmpty()) throw new NoSuchElementException();
        var row = rows.get(0);
        if (!catalog.manager() && actor.id() != Long.parseLong(row.get("user_id"))) throw new SecurityException();
        var day = LocalDate.parse(row.get("reservation_date"));
        var start = LocalTime.parse(row.get("start_time"));
        var end = LocalTime.parse(row.get("end_time"));
        String old = row.get("status");
        boolean pending = old.equals("PENDING_APPROVAL");
        boolean approved = old.equals("APPROVED");
        String next;
        if (pending && action.equals("approve")) {
            available(resource, day, start, end, id);
            if (catalog.query("""
                    SELECT u.id FROM users u JOIN resources r ON r.department_id=u.department_id
                    WHERE u.id=? AND r.id=? AND NOT u.blocked AND u.role IN ('Student','Faculty Member')
                    FOR SHARE
                    """, row.get("user_id"), resource).isEmpty()) {
                throw new IllegalArgumentException("The requester no longer has access to this resource.");
            }
            next = "APPROVED";
        } else if (pending && action.equals("reject")) {
            if (reason.isBlank() || reason.length() > 500) {
                throw new IllegalArgumentException("Give a reason for declining (1 to 500 characters).");
            }
            next = "REJECTED";
        } else if (action.equals("cancel") && (pending || approved)
                && (catalog.manager() || day.atTime(start).isAfter(LocalDateTime.now()))) {
            next = "CANCELLED";
        } else if (action.equals("complete") && approved && !day.atTime(end).isAfter(LocalDateTime.now())) {
            next = "COMPLETED";
        } else {
            throw new IllegalArgumentException("This action is no longer available. Refresh the reservations list.");
        }
        String comment = next.equals("REJECTED") ? reason : null;
        catalog.update("UPDATE reservations SET status=?, rejection_reason=? WHERE reservation_id=?", next, comment, id);
        catalog.update("""
                INSERT INTO reservation_approval_history(reservation_id,action_by,old_status,new_status,comment)
                VALUES(?,?,?,?,?)
                """, id, actor.id(), old, next, comment);
    }
}
