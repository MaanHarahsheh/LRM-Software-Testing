<%@ include file="../resource/header.jspf" %>
<h1>My reservations</h1>
<nav>
    <a href="<%= root %>/reservation/create">New reservation</a>
    <a href="<%= root %>/reservation/history">View history</a>
</nav>
<%@ include file="../resource/reservations.jsp" %>
