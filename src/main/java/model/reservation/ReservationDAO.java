package model.reservation;

import DTO.ReservationDTO;
import DTO.ReservationHistoryDTO;
import model.User.Account;
import model.resource.Catalog;
import java.sql.*;
import java.util.*;

/** The reservation list and event history share the same account and department scope. */
public final class ReservationDAO {
    private final Connection db;
    private final Account actor;

    public ReservationDAO(Connection db, Account actor) {
        this.db = db;
        this.actor = actor;
    }

    private PreparedStatement scoped(String select, Long resource, String order) throws SQLException {
        var catalog = new Catalog(db, actor);
        String sql = select + """
                 JOIN resources r ON r.id=b.resource_id
                 JOIN departments d ON d.id=r.department_id
                 JOIN users u ON u.id=b.user_id
                 WHERE (? IS NULL OR b.resource_id=?) AND
                """ + (catalog.manager() ? catalog.scope() : "b.user_id=?") + order;
        var ps = db.prepareStatement(sql);
        ps.setObject(1, resource);
        ps.setObject(2, resource);
        ps.setLong(3, actor.id());
        if (catalog.manager()) {
            ps.setString(4, actor.role());
            ps.setLong(5, actor.version());
        }
        return ps;
    }

    public List<ReservationDTO> list(Long resource) throws SQLException {
        String sql = """
                SELECT b.*, r.name AS resource_name, r.type AS resource_type, u.full_name, u.university_id
                FROM reservations b
                """;
        var result = new ArrayList<ReservationDTO>();
        try (var ps = scoped(sql, resource, " ORDER BY (b.status='PENDING_APPROVAL') DESC, b.reservation_date DESC,b.start_time DESC");
             var rs = ps.executeQuery()) {
            while (rs.next()) result.add(mapRow(rs));
        }
        return result;
    }

    public List<ReservationHistoryDTO> history(Long resource) throws SQLException {
        String sql = """
                SELECT h.* FROM reservation_approval_history h
                JOIN reservations b ON b.reservation_id=h.reservation_id
                """;
        var result = new ArrayList<ReservationHistoryDTO>();
        try (var ps = scoped(sql, resource, " ORDER BY h.action_at DESC, h.history_id DESC");
             var rs = ps.executeQuery()) {
            while (rs.next()) result.add(mapHistoryRow(rs));
        }
        return result;
    }

    public long lookupResourceId(long id) throws SQLException {
        try (var ps = db.prepareStatement("SELECT resource_id FROM reservations WHERE reservation_id=?")) {
            ps.setLong(1, id);
            try (var rs = ps.executeQuery()) {
                if (!rs.next()) throw new NoSuchElementException();
                return rs.getLong(1);
            }
        }
    }

    private ReservationDTO mapRow(ResultSet rs) throws SQLException {
        ReservationDTO dto = new ReservationDTO();
        dto.setReservationId(rs.getInt("reservation_id"));
        dto.setUserId(rs.getLong("user_id"));
        dto.setResourceId(rs.getLong("resource_id"));
        dto.setResourceName(rs.getString("resource_name"));
        dto.setResourceType(rs.getString("resource_type"));
        dto.setReservationDate(rs.getDate("reservation_date"));
        dto.setStartTime(rs.getTime("start_time"));
        dto.setEndTime(rs.getTime("end_time"));
        dto.setPurpose(rs.getString("purpose"));
        dto.setNotes(rs.getString("notes"));
        dto.setStatus(rs.getString("status"));
        dto.setRejectionReason(rs.getString("rejection_reason"));
        dto.setCreatedAt(rs.getTimestamp("created_at"));
        dto.setRequester(rs.getString("full_name"), rs.getString("university_id"));
        return dto;
    }

    private ReservationHistoryDTO mapHistoryRow(ResultSet rs) throws SQLException {
        ReservationHistoryDTO h = new ReservationHistoryDTO();
        h.setHistoryId(rs.getInt("history_id"));
        h.setReservationId(rs.getInt("reservation_id"));
        h.setActionBy(rs.getLong("action_by"));
        h.setOldStatus(rs.getString("old_status"));
        h.setNewStatus(rs.getString("new_status"));
        h.setComment(rs.getString("comment"));
        h.setActionAt(rs.getTimestamp("action_at"));
        return h;
    }
}
