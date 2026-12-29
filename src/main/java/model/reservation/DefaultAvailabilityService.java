package model.reservation;

import model.DatabaseConnection;
import java.sql.*;
import java.time.*;

public final class DefaultAvailabilityService implements AvailabilityService {
    @Override
    public boolean isAvailable(Connection conn, long resourceId, Date date,
                               Time start, Time end, Integer exclude) throws SQLException {
        if (date == null || start == null || end == null || !end.after(start)) return false;
        LocalDate day = date.toLocalDate();
        if (!day.atTime(start.toLocalTime()).isAfter(LocalDateTime.now())) return false;
        String sql = """
                SELECT id FROM resources WHERE id=? AND status='Available'
                AND opens_at<=? AND closes_at>=?
                AND NOT EXISTS (SELECT 1 FROM resource_maintenance m WHERE m.resource_id=resources.id
                    AND m.starts_at < ? AND m.ends_at > ?)
                """;
        try (var ps = conn.prepareStatement(sql)) {
            ps.setLong(1, resourceId);
            ps.setTime(2, start);
            ps.setTime(3, end);
            ps.setObject(4, day.atTime(end.toLocalTime()));
            ps.setObject(5, day.atTime(start.toLocalTime()));
            try (var rs = ps.executeQuery()) {
                if (!rs.next()) return false;
            }
        }
        return !hasReservationConflict(conn, resourceId, day, start.toLocalTime(), end.toLocalTime(),
                exclude == null ? 0 : exclude);
    }

    @Override
    public boolean isAvailableReadOnly(long resourceId, Date date, Time start, Time end) throws SQLException {
        try (var conn = DatabaseConnection.getConnection()) {
            return isAvailable(conn, resourceId, date, start, end, null);
        }
    }

    // Within the booking transaction, read current rows after obtaining the resource lock.
    public static boolean hasReservationConflict(Connection db, long resource, LocalDate day,
                                                  LocalTime start, LocalTime end, long exclude) throws SQLException {
        String sql = """
                SELECT reservation_id FROM reservations WHERE resource_id=? AND reservation_date=?
                  AND start_time < ? AND end_time > ? AND reservation_id <> ?
                  AND status IN ('PENDING_APPROVAL','APPROVED')
                """ + (db.getAutoCommit() ? "" : " FOR UPDATE");
        try (var ps = db.prepareStatement(sql)) {
            ps.setLong(1, resource);
            ps.setObject(2, day);
            ps.setObject(3, end);
            ps.setObject(4, start);
            ps.setLong(5, exclude);
            try (var rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }
}
