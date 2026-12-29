<%@ page contentType="text/html; charset=UTF-8" %>
<%@ page import="DTO.FacultyDTO,DTO.DepartmentDTO,filter.SessionKeys,java.util.List" %>
<%@ include file="../../components/escape.jspf" %>
<%
    List<FacultyDTO> faculties = (List<FacultyDTO>) request.getAttribute("faculties");
    String error = (String) request.getAttribute("error");
    String token = (String) session.getAttribute(SessionKeys.FORM_TOKEN);
    String url = request.getContextPath() + "/user/manage/faculties";
%>
<!DOCTYPE html>
<html lang="en">
<head>
    <title>Faculties and departments | Laboratories Resource Management</title>
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <link rel="stylesheet" href="<%= request.getContextPath() %>/style.css">
</head>
<body>
<main class="directory faculties">
    <a href="<%= request.getContextPath() %>/user/account">My account</a>
    <h1>Faculties and departments</h1>
    <% if (error != null) { %>
        <p role="alert"><%= escapeHtml(error) %></p>
    <% } %>
    <form method="post" action="<%= url %>">
        <input type="hidden" name="token" value="<%= token %>">
        <label>New faculty <input name="name" maxlength="150" required></label>
        <button name="action" value="createFaculty">Add faculty</button>
    </form>
    <% for (FacultyDTO faculty : faculties) { %>
        <section>
            <h2><%= escapeHtml(faculty.name()) %></h2>
            <details>
                <summary>Edit faculty</summary>
                <form method="post" action="<%= url %>">
                    <input type="hidden" name="token" value="<%= token %>">
                    <input type="hidden" name="facultyId" value="<%= faculty.id() %>">
                    <label>Faculty name
                        <input name="name" maxlength="150" required value="<%= escapeHtml(faculty.name()) %>">
                    </label>
                    <button name="action" value="renameFaculty">Rename faculty</button>
                    <button class="delete" name="action" value="deleteFaculty" formnovalidate
                            onclick="return confirm('Delete this faculty?')">Delete faculty</button>
                </form>
            </details>
            <h3>Departments</h3>
            <% if (faculty.departments().isEmpty()) { %>
                <p>Add a department to make this faculty available during registration.</p>
            <% } %>
            <% for (DepartmentDTO department : faculty.departments()) { %>
                <details>
                    <summary><%= escapeHtml(department.name()) %></summary>
                    <form method="post" action="<%= url %>">
                        <input type="hidden" name="token" value="<%= token %>">
                        <input type="hidden" name="departmentId" value="<%= department.id() %>">
                        <label>Department name
                            <input name="name" maxlength="150" required value="<%= escapeHtml(department.name()) %>">
                        </label>
                        <label>Faculty
                            <select name="facultyId" required>
                                <% for (FacultyDTO option : faculties) { %>
                                    <option value="<%= option.id() %>" <%= option.id() == department.facultyId() ? "selected" : "" %>>
                                        <%= escapeHtml(option.name()) %>
                                    </option>
                                <% } %>
                            </select>
                        </label>
                        <button name="action" value="updateDepartment">Save department</button>
                        <button class="delete" name="action" value="deleteDepartment" formnovalidate
                                onclick="return confirm('Delete this department?')">Delete department</button>
                    </form>
                    <p>Moving a department changes the faculty for everyone in it.</p>
                </details>
            <% } %>
            <form method="post" action="<%= url %>">
                <input type="hidden" name="token" value="<%= token %>">
                <input type="hidden" name="facultyId" value="<%= faculty.id() %>">
                <label>New department <input name="name" maxlength="150" required></label>
                <button name="action" value="createDepartment">Add department</button>
            </form>
        </section>
    <% } %>
</main>
</body>
</html>
