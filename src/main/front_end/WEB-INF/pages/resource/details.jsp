<%@ include file="header.jspf" %>
<% String id = row.get("id"); %>
<main>
    <div class="account-heading">
        <h1><%= escapeHtml(row.get("name")) %></h1>
        <% if (manager) { %><a href="<%= base %>edit?id=<%= id %>">Edit resource</a><% } %>
    </div>
    <% if (!row.get("image_type").isEmpty()) { %>
        <img src="<%= base %>image?id=<%= id %>" alt="<%= escapeHtml(row.get("name")) %>">
    <% } %>
    <dl class="profile-info">
        <dt>Status</dt><dd><%= escapeHtml(row.get("effective_status")) %></dd>
        <dt>Operating hours</dt><dd><%= row.get("opens_at") %> to <%= row.get("closes_at") %></dd>
        <% for (String key : List.of("type","category","description","department","location","capacity")) {
            if (!row.get(key).isEmpty()) { %>
            <dt><%= Character.toUpperCase(key.charAt(0)) + key.substring(1) %></dt>
            <dd><%= escapeHtml(row.get(key)) %></dd>
        <% }} for (ResourceFactory.Field field : factory.fields) { %>
            <dt><%= field.label() %></dt><dd><%= escapeHtml(row.get(field.key())) %></dd>
        <% } %>
    </dl>
    <% if (!manager && "Available".equals(row.get("status"))) { %>
    <section class="registration" id="request">
        <h2>Request a reservation</h2>
        <p>Choose a future time within operating hours. A laboratory administrator will review your request.</p>
        <form method="post" action="<%= root %>/reservation/create">
            <input type="hidden" name="token" value="<%= token %>">
            <input type="hidden" name="resourceId" value="<%= id %>">
            <label>Date <input type="date" name="date" min="<%= java.time.LocalDate.now() %>" required></label>
            <label>Start time <input type="time" name="start" min="<%= row.get("opens_at") %>" max="<%= row.get("closes_at") %>" required></label>
            <label>End time <input type="time" name="end" min="<%= row.get("opens_at") %>" max="<%= row.get("closes_at") %>" required></label>
            <% if ("Faculty Member".equals(session.getAttribute(SessionKeys.ROLE))) { %>
            <label>Purpose
                <select name="purpose">
                    <option value="RESEARCH">Research</option>
                    <option value="TEACHING">Teaching</option>
                </select>
            </label>
            <% } else { %><p>Purpose &middot; Academic</p><% } %>
            <label>Notes (optional) <textarea name="notes" maxlength="500"></textarea></label>
            <button>Submit request</button>
        </form>
    </section>
    <% } else if (!manager) { %>
        <p>This resource is not accepting reservations.</p>
    <% } else { %>
    <div class="directory">
    <nav>
        <% if (mapped(application,"/reservation/*")) { %>
            <a href="<%= root %>/reservation/history?resourceId=<%= id %>">Reservation history</a>
        <% } if (mapped(application,"/admin/*")) { %>
            <a href="<%= root %>/admin/utilization?resourceId=<%= id %>">Utilization report</a>
        <% } if (mapped(application,"/maintenance/*")) { %>
            <a href="<%= root %>/maintenance/list?resourceId=<%= id %>">Maintenance</a>
        <% } %>
    </nav>
    <section>
        <h2>Availability</h2>
        <% if (!row.get("status").equals(row.get("effective_status"))) { %>
            <p>After maintenance this resource will be <%= escapeHtml(row.get("status")) %>.</p>
        <% } %>
        <form method="post" action="<%= base %>activate">
            <input type="hidden" name="token" value="<%= token %>">
            <input type="hidden" name="id" value="<%= id %>">
            <button>Make available</button>
            <button formaction="<%= base %>unavailable">Mark unavailable</button>
            <button formaction="<%= base %>deactivate">Deactivate</button>
        </form>
    </section>
    <section>
        <details><summary>Delete resource</summary>
            <form method="post" action="<%= base %>delete">
                <input type="hidden" name="token" value="<%= token %>">
                <input type="hidden" name="id" value="<%= id %>">
                <button class="delete">Permanently delete this resource</button>
            </form>
        </details>
    </section>
    </div>
    <% } %>
</main>
</body></html>
