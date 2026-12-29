<%@ include file="../resource/header.jspf" %>
<main class="registration">
    <h1>New reservation</h1>
    <% if (rows(request,"resources").isEmpty()) { %>
        <p>No resources are currently available in your department.</p>
    <% } else { %>
    <form action="<%= root %>/reservation/create" method="post">
        <input type="hidden" name="token" value="<%= token %>">
        <label>Resource
            <select name="resourceId" required>
                <% for (Map<String,String> r : rows(request,"resources")) { %>
                    <option value="<%= r.get("id") %>"><%= escapeHtml(r.get("name")) %> (<%= escapeHtml(r.get("type")) %>)</option>
                <% } %>
            </select>
        </label>
        <label>Date <input type="date" name="reservationDate" min="<%= java.time.LocalDate.now() %>" required></label>
        <label>Start time <input type="time" name="startTime" required></label>
        <label>End time <input type="time" name="endTime" required></label>
        <% if ("Faculty Member".equals(session.getAttribute(SessionKeys.ROLE))) { %>
            <label>Purpose
                <select name="purpose" required>
                    <option value="RESEARCH">Research</option>
                    <option value="TEACHING">Teaching</option>
                </select>
            </label>
        <% } else { %><p>Purpose &middot; Academic</p><% } %>
        <label>Notes (optional) <textarea name="notes" rows="3" maxlength="500"></textarea></label>
        <button>Submit request</button>
    </form>
    <% } %>
</main>
</body></html>
