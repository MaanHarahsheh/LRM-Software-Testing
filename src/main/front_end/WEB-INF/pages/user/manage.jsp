<%@ page contentType="text/html; charset=UTF-8" import="filter.SessionKeys,model.User,java.util.List" %>
<%@ include file="../../components/escape.jspf" %>
<%
    User.Account account = (User.Account) request.getAttribute("account");
    List<User.DirectoryEntry> users = (List<User.DirectoryEntry>) request.getAttribute("users");
    String error = (String) request.getAttribute("error");
%>
<!DOCTYPE html>
<html lang="en">
<head>
    <title>Manage users | Laboratories Resource Management</title>
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <link rel="stylesheet" href="<%= request.getContextPath() %>/style.css">
</head>
<body>
<main class="directory">
    <a href="<%= request.getContextPath() %>/user/account">My account</a>
    <h1>Manage users</h1>
    <p>Pending registrations appear first. Verify the applicant's identity and requested role before approving access.</p>
    <% if (error != null) { %>
        <p role="alert"><%= escapeHtml(error) %></p>
    <% } %>
    <% for (User.DirectoryEntry user : users) { %>
        <section>
            <h2><%= escapeHtml(user.name()) %></h2>
            <p><%= escapeHtml(user.email()) %> &middot; University ID <%= escapeHtml(user.universityId()) %></p>
            <p><%= escapeHtml(user.faculty()) %> / <%= escapeHtml(user.department()) %></p>
            <% if (!"APPROVED".equals(user.approvalStatus())) { %>
                <p><strong><%= "PENDING".equals(user.approvalStatus()) ? "Pending approval" : "Declined" %></strong>
                    &middot; Requested role: <%= escapeHtml(user.requestedRole()) %></p>
                <% if ("PENDING".equals(user.approvalStatus())) { %>
                    <form method="post" action="<%= request.getContextPath() %>/user/manage">
                        <input type="hidden" name="token" value="<%= session.getAttribute(SessionKeys.FORM_TOKEN) %>">
                        <input type="hidden" name="targetId" value="<%= user.id() %>">
                        <button name="action" value="approve">Approve account</button>
                        <button class="delete" name="action" value="decline">Decline account</button>
                    </form>
                <% } else { %>
                    <form method="post" action="<%= request.getContextPath() %>/user/manage">
                        <input type="hidden" name="token" value="<%= session.getAttribute(SessionKeys.FORM_TOKEN) %>">
                        <input type="hidden" name="targetId" value="<%= user.id() %>">
                        <button class="delete" name="action" value="delete"
                                onclick="return confirm('Delete this request so the applicant can register again?')">Delete declined request</button>
                    </form>
                <% } %>
            <% } else { %>
                <p><%= escapeHtml(user.role()) %> &middot; <strong><%= user.blocked() ? "Blocked" : "Active" %></strong></p>
            <% } %>
            <% if (account.id() != user.id() && "APPROVED".equals(user.approvalStatus())) { %>
                <form method="post" action="<%= request.getContextPath() %>/user/manage">
                    <input type="hidden" name="token" value="<%= session.getAttribute(SessionKeys.FORM_TOKEN) %>">
                    <input type="hidden" name="targetId" value="<%= user.id() %>">
                    <label>Role
                        <select name="role">
                            <% for (String role : User.ROLES) { %>
                                <option <%= role.equals(user.role()) ? "selected" : "" %>><%= role %></option>
                            <% } %>
                        </select>
                    </label>
                    <button name="action" value="role">Save role</button>
                    <button name="action" value="<%= user.blocked() ? "unblock" : "block" %>">
                        <%= user.blocked() ? "Unblock" : "Block" %>
                    </button>
                    <button class="delete" name="action" value="delete"
                            onclick="return confirm('Permanently delete this account?')">Delete account</button>
                </form>
            <% } %>
        </section>
    <% } %>
</main>
</body>
</html>
