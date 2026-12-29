<%@ page import="filter.SessionKeys" %>
<!DOCTYPE html>
<%-- The page language helps screen readers pronounce the text correctly. --%>
<html lang="en">
<head>
    <title>Laboratories Resource Management</title>
    <%-- Declare the text encoding and use the device width for the mobile layout. --%>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <%-- The context path points to this deployment (for example /L.R.M), so both asset URLs follow it. --%>
    <link rel="stylesheet" href="<%= request.getContextPath() %>/style.css">
    <%-- defer lets the browser parse the link below before the script looks it up. --%>
    <script defer src="<%= request.getContextPath() %>/script.js"></script>
</head>
<body>

    <h1>Laboratories Resource Management</h1>
    <% if (session.getAttribute(SessionKeys.USER_ID) == null) { %>
        <p><a href="<%= request.getContextPath() %>/user/login">Log in</a></p>
        <p><a href="<%= request.getContextPath() %>/user/register">Create an account</a></p>
    <% } else { %>
        <p><a href="<%= request.getContextPath() %>/user/account">My account</a></p>
    <% } %>

    <p>Context Path: <%= request.getContextPath() %></p>

    <%-- The ID connects this link to script.js. Its URL routes the request to UserServlet. --%>
    <a id="user-link" href="<%= request.getContextPath() %>/user/">
        Test User Servlet
    </a>

</body>
</html>
