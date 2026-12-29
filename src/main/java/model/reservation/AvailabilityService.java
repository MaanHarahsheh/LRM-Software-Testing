package model.reservation;

import java.sql.Connection;
import java.sql.Date;
import java.sql.SQLException;
import java.sql.Time;

public interface AvailabilityService {
    /**
     * Checks availability on an active transaction connection.
     * Callers performing writes MUST lock the resource row first (FOR UPDATE).
     */
    boolean isAvailable(Connection conn, long resourceId, Date reservationDate,
                        Time startTime, Time endTime, Integer excludeReservationId) throws SQLException;

    /**
     * Read-only availability check for search screens (e.g., S4).
     * Never rely on this result alone for saving a booking; always recheck under lock.
     */
    boolean isAvailableReadOnly(long resourceId, Date reservationDate,
                                Time startTime, Time endTime) throws SQLException;
}
