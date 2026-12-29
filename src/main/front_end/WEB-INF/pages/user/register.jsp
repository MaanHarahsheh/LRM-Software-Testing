<%@ page contentType="text/html; charset=UTF-8" session="false" %>
<%@ page import="model.User,model.User.Choices" %>
<%@ include file="../../components/escape.jspf" %>
<%
    // The servlet supplies these attributes for the current request.
    Choices choices = (Choices) request.getAttribute("choices");
    String error = (String) request.getAttribute("error");
    boolean success = Boolean.TRUE.equals(request.getAttribute("success"));
%>
<!DOCTYPE html>
<html lang="en">
<head>
    <title>Register | Laboratories Resource Management</title>
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <link rel="stylesheet" href="<%= request.getContextPath() %>/style.css">
    <script defer src="<%= request.getContextPath() %>/script.js"></script>
</head>
<body>
<main class="registration">
    <a href="<%= request.getContextPath() %>/">Home</a>
    <h1><%= success ? "Request submitted" : "Request an account" %></h1>
    <% if (error != null) { %>
        <p role="alert"><%= escapeHtml(error) %></p>
    <% } %>

    <% if (success) { %>
        <p role="status">Your request for a <strong><%= escapeHtml((String) request.getAttribute("registeredRole")) %></strong> account is awaiting System Administrator approval. You can log in after approval.</p>
        <a href="<%= request.getContextPath() %>/user/login">Log in</a>
    <% } else if (choices == null || choices.faculties().isEmpty()) { %>
        <% if (error == null) { %>
            <p>Registration opens when a faculty and department are available.</p>
        <% } %>
    <% } else { %>
        <form method="post" action="<%= request.getContextPath() %>/user/register">
            <%-- Keep submitted values after a validation error. Always leave the password blank. --%>

            <%@ include file="../../components/profile-fields.jspf" %>
            <label>Requested role
                <select name="accountType" required aria-describedby="approval-note">
                    <% for (String type : User.ACCOUNT_TYPES) { %>
                        <option <%= type.equals(request.getParameter("accountType")) ? "selected" : "" %>><%= type %></option>
                    <% } %>
                </select>
            </label>
            <small id="approval-note">A System Administrator must approve every registration before you can log in. Laboratory administrators also need a department assignment.</small>
            <label>Password (15 to 128 characters)
                <input type="password" name="password" autocomplete="new-password" minlength="15" maxlength="128" required>
            </label>

            <button type="submit">Submit account request</button>
        </form>
    <% } %>
</main>
</body>
</html>
