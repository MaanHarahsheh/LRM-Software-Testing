<%@ include file="../resource/header.jspf" %>
<%@ page import="DTO.ReservationHistoryDTO" %>
<h1>Reservation status history</h1>
<div style="overflow-x:auto">
    <table border="1" cellpadding="8" cellspacing="0">
        <thead>
            <tr>
                <th>History ID</th>
                <th>Reservation ID</th>
                <th>Action By (User ID)</th>
                <th>Old Status</th>
                <th>New Status</th>
                <th>Comment</th>
                <th>Action At</th>
            </tr>
        </thead>
        <tbody>
            <%
                List<ReservationHistoryDTO> list = (List<ReservationHistoryDTO>) request.getAttribute("history");
                if (list != null && !list.isEmpty()) {
                    for (ReservationHistoryDTO h : list) {
            %>
            <tr>
                <td><%= h.getHistoryId() %></td>
                <td><%= h.getReservationId() %></td>
                <td><%= h.getActionBy() %></td>
                <td><%= h.getOldStatus() != null ? escapeHtml(h.getOldStatus()) : "-" %></td>
                <td><strong><%= escapeHtml(h.getNewStatus()) %></strong></td>
                <td><%= h.getComment() != null ? escapeHtml(h.getComment()) : "-" %></td>
                <td><%= h.getActionAt() %></td>
            </tr>
            <%
                    }
                } else {
            %>
            <tr>
                <td colspan="7">No history records found.</td>
            </tr>
            <% } %>
        </tbody>
    </table>
</div>
</body></html>
