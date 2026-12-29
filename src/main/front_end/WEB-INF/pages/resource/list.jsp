<%@ include file="header.jspf" %>
<main class="directory">
    <h1><%= manager ? "Manage resources" : "Resources" %></h1>
    <nav>
        <a href="<%= base %>list">All resources</a>
        <a href="<%= base %>list?available=1">Available only</a>
        <% if (mapped(application,"/search/*")) { %><a href="<%= root %>/search/">Advanced search</a><% } %>
    </nav>
    <% if (rows(request,"resources").isEmpty()) { %>
        <% if ("1".equals(request.getParameter("available"))) { %>
            <p>No resources are currently available.</p>
        <% } else if (system) { %>
            <p>Create a category in Categories and assignments, then choose Add resource.</p>
        <% } else if (manager) { %>
            <p>No resources yet. A system administrator must assign you a department before you can add resources.</p>
        <% } else { %>
            <p>No resources have been added to your department yet. Contact your laboratory administrator.</p>
        <% } %>
    <% } for (Map<String,String> item : rows(request,"resources")) { %>
        <section>
            <h2><a href="<%= base %>details?id=<%= item.get("id") %>"><%= escapeHtml(item.get("name")) %></a></h2>
            <p><strong><%= escapeHtml(item.get("effective_status")) %></strong> &middot;
                <%= escapeHtml(item.get("type")) %> &middot; <%= escapeHtml(item.get("category")) %></p>
            <p><%= escapeHtml(item.get("department")) %> &middot; <%= escapeHtml(item.get("location")) %></p>
            <% if (manager) { %><a href="<%= base %>edit?id=<%= item.get("id") %>">Edit</a><% } %>
            <% if (!manager && "Available".equals(item.get("effective_status"))) { %>
                <a href="<%= base %>details?id=<%= item.get("id") %>#request">Request reservation</a>
            <% } %>
        </section>
    <% } %>
</main>
</body></html>
