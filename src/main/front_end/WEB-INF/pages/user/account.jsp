<%@ page contentType="text/html; charset=UTF-8" import="filter.SessionKeys" %>
<%@ page import="model.User,DTO.UserDTO" %>
<%@ include file="../../components/escape.jspf" %>
<%
    User.Choices choices = (User.Choices) request.getAttribute("choices");
    User.Account account = (User.Account) request.getAttribute("account");
    String error = (String) request.getAttribute("error");
    boolean editing = error != null || "1".equals(request.getParameter("edit"));
    String accountUrl = request.getContextPath() + "/user/account";
%>
<!DOCTYPE html>
<html lang="en">
<head>
    <title>My account | Laboratories Resource Management</title>
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <link rel="stylesheet" href="<%= request.getContextPath() %>/style.css">
    <script defer src="<%= request.getContextPath() %>/script.js"></script>
</head>
<body>
<main class="registration">
    <a href="<%= request.getContextPath() %>/">Home</a>
    <div class="account-heading">
        <h1><%= editing ? "Edit profile" : "My account" %></h1>
        <% if (!editing) { %>
            <a href="<%= accountUrl %>?edit=1"><span aria-hidden="true">&#9998;</span> Edit profile</a>
        <% } %>
    </div>
    <p>Signed in as <%= escapeHtml(account.role()) %></p>
    <p><a href="<%= request.getContextPath() %>/resource/list">Browse resources</a></p>
    <p><a href="<%= request.getContextPath() %>/reservation/list"><%= User.SYSTEM_ADMIN.equals(account.role())
            || "Laboratory Administrator".equals(account.role()) ? "Reservation requests" : "My reservations" %></a></p>
    <% if (User.SYSTEM_ADMIN.equals(account.role())) { %>
        <p><a href="<%= request.getContextPath() %>/user/manage">Manage users</a></p>
        <p><a href="<%= request.getContextPath() %>/user/manage/faculties">Manage faculties and departments</a></p>
    <% } %>
    <% if (error != null) { %>
        <p role="alert"><%= escapeHtml(error) %></p>
    <% } else if ("1".equals(request.getParameter("saved"))) { %>
        <p role="status">Profile saved.</p>
    <% } %>
    <% if (editing) { %>
    <form method="post" action="<%= accountUrl %>">
        <input type="hidden" name="token" value="<%= session.getAttribute(SessionKeys.FORM_TOKEN) %>">
        <%@ include file="../../components/profile-fields.jspf" %>
        <button type="submit">Save profile</button>
        <a href="<%= accountUrl %>">Cancel</a>
    </form>
    <% } else {
        UserDTO profile = (UserDTO) request.getAttribute("profile");
        String facultyName = choices.faculties().get(profile.facultyId());
        String departmentName = choices.departments().getOrDefault(profile.facultyId(), java.util.Map.of())
                .get(profile.departmentId());
    %>
    <dl class="profile-info">
        <dt>Full name</dt>
        <dd><%= escapeHtml(profile.fullName()) %></dd>
        <dt>University email</dt>
        <dd><%= escapeHtml(profile.email()) %></dd>
        <dt>University ID</dt>
        <dd><%= escapeHtml(profile.universityId()) %></dd>
        <dt>Faculty</dt>
        <dd><%= escapeHtml(facultyName) %></dd>
        <dt>Department</dt>
        <dd><%= escapeHtml(departmentName) %></dd>
    </dl>
    <% } %>
    <hr>
    <%-- A POST form keeps a link or page refresh from logging the user out. --%>
    <form method="post" action="<%= request.getContextPath() %>/user/logout">
        <input type="hidden" name="token" value="<%= session.getAttribute(SessionKeys.FORM_TOKEN) %>">
        <button type="submit">Log out</button>
    </form>
</main>
</body>
</html>
