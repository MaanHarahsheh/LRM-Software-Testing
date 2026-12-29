<%@ page contentType="text/html; charset=UTF-8" import="filter.SessionKeys,model.DemoAccounts.Demo" %>
<!DOCTYPE html>
<html lang="en">
<head>
    <title>Log in | Laboratories Resource Management</title>
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <link rel="stylesheet" href="<%= request.getContextPath() %>/style.css">
</head>
<body>
<main class="registration">
    <a href="<%= request.getContextPath() %>/">Home</a>
    <h1>Log in</h1>
    <% if (request.getAttribute("error") != null) { %>
        <p role="alert"><%= request.getAttribute("error") %></p>
    <% } %>
    <form method="post" action="<%= request.getContextPath() %>/user/login">
        <input type="hidden" name="token" value="<%= session.getAttribute(SessionKeys.FORM_TOKEN) %>">
        <label>University email
            <input type="email" name="email" autocomplete="username" maxlength="254" required>
        </label>
        <label>Password
            <input type="password" name="password" autocomplete="current-password" maxlength="128" required>
        </label>
        <button type="submit">Log in</button>
    </form>
    <p><a href="<%= request.getContextPath() %>/user/register">Create an account</a></p>
    <% if (Boolean.TRUE.equals(request.getAttribute("localDemo"))) { %>
        <section class="demo-logins">
            <h2>Try a demo account</h2>
            <form method="post" action="<%= request.getContextPath() %>/user/login">
                <input type="hidden" name="token" value="<%= session.getAttribute(SessionKeys.FORM_TOKEN) %>">
                <% for (Demo demo : Demo.values()) { %>
                    <button type="submit" name="demo" value="<%= demo.name() %>"><%= demo.role %></button>
                <% } %>
            </form>
        </section>
    <% } %>
</main>
</body>
</html>
