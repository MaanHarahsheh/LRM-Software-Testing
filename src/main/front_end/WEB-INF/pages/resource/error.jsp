<%@ include file="header.jspf" %>
<main>
    <h1>Resource request failed</h1>
    <p role="alert"><%= escapeHtml((String) request.getAttribute("error")) %></p>
    <p>No changes were saved. Go back to correct the form or <a href="<%= base %>list">return to resources</a>.</p>
</main>
</body></html>
