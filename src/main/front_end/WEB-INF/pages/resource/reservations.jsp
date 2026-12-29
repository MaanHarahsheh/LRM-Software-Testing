<%@ page import="DTO.ReservationDTO,java.time.LocalDateTime" %>
<% List<ReservationDTO> bookings = (List<ReservationDTO>) request.getAttribute("bookings"); %>
<main class="directory faculties">
    <% if (request.getParameter("resourceId") != null) { %>
        <p>Showing one resource. <a href="<%= root %>/reservation/list">Show all reservations</a></p>
    <% } %>
    <% if (bookings.isEmpty()) { %>
        <p><%= manager ? "No requests for your resources yet." : "You have no reservations here." %></p>
        <a href="<%= base %>list">Browse resources</a>
    <% } for (ReservationDTO b : bookings) {
        String status = b.getStatus();
        boolean pending = "PENDING_APPROVAL".equals(status);
        boolean approved = "APPROVED".equals(status);
        boolean upcoming = b.getReservationDate().toLocalDate().atTime(b.getStartTime().toLocalTime()).isAfter(LocalDateTime.now());
        boolean finished = !b.getReservationDate().toLocalDate().atTime(b.getEndTime().toLocalTime()).isAfter(LocalDateTime.now());
    %>
        <section>
            <h2><a href="<%= base %>details?id=<%= b.getResourceId() %>"><%= escapeHtml(b.getResourceName()) %></a></h2>
            <p>#<%= b.getReservationId() %> &middot; <strong><%= pending ? "Pending approval" : escapeHtml(status) %></strong>
                &middot; <%= b.getReservationDate() %> &middot; <%= b.getStartTime() %> to <%= b.getEndTime() %></p>
            <% if (manager) { %>
                <p>Requested by <%= escapeHtml(b.getFullName()) %> (<%= escapeHtml(b.getUniversityId()) %>)</p>
            <% } %>
            <p><%= escapeHtml(b.getPurpose()) %> &middot; <%= escapeHtml(b.getNotes()) %></p>
            <% if (b.getRejectionReason() != null) { %>
                <p>Reason for declining &mdash; <%= escapeHtml(b.getRejectionReason()) %></p>
            <% } if ((pending || approved) && (manager || upcoming)) { %>
            <form method="post" action="<%= root %>/reservation/cancel">
                <input type="hidden" name="token" value="<%= token %>">
                <input type="hidden" name="resourceId" value="<%= b.getResourceId() %>">
                <input type="hidden" name="id" value="<%= b.getReservationId() %>">
                <% if (manager && pending) { %>
                    <% if (upcoming) { %>
                        <button formaction="<%= root %>/reservation/approve" formnovalidate>Approve</button>
                    <% } %>
                    <label>Reason for declining <input name="reason" maxlength="500" required></label>
                    <button formaction="<%= root %>/reservation/reject">Decline</button>
                <% } else if (manager && finished) { %>
                    <button formaction="<%= root %>/reservation/complete">Mark completed</button>
                <% } else { %>
                    <button class="delete">Cancel reservation</button>
                <% } %>
            </form>
            <% } %>
        </section>
    <% } %>
</main>
</body></html>
