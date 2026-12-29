package DTO;

import java.sql.Timestamp;

public class ReservationHistoryDTO {
    private int historyId;
    private int reservationId;
    private long actionBy;
    private String oldStatus;
    private String newStatus;
    private String comment;
    private Timestamp actionAt;

    public int getHistoryId() { return historyId; }
    public void setHistoryId(int historyId) { this.historyId = historyId; }

    public int getReservationId() { return reservationId; }
    public void setReservationId(int reservationId) { this.reservationId = reservationId; }

    public long getActionBy() { return actionBy; }
    public void setActionBy(long actionBy) { this.actionBy = actionBy; }

    public String getOldStatus() { return oldStatus; }
    public void setOldStatus(String oldStatus) { this.oldStatus = oldStatus; }

    public String getNewStatus() { return newStatus; }
    public void setNewStatus(String newStatus) { this.newStatus = newStatus; }

    public String getComment() { return comment; }
    public void setComment(String comment) { this.comment = comment; }

    public Timestamp getActionAt() { return actionAt; }
    public void setActionAt(Timestamp actionAt) { this.actionAt = actionAt; }
}
