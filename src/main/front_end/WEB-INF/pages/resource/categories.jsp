<%@ include file="header.jspf" %>
<main class="directory faculties">
    <h1>Categories and assignments</h1>
    <section>
        <h2>Resource categories</h2>
        <form method="post">
            <input type="hidden" name="token" value="<%= token %>">
            <label>New category <input name="name" maxlength="100" required></label>
            <button name="action" value="add">Add category</button>
        </form>
        <% for (Map<String,String> c : rows(request,"categories")) { %>
        <form method="post">
            <input type="hidden" name="token" value="<%= token %>">
            <input type="hidden" name="id" value="<%= c.get("id") %>">
            <input aria-label="Category name" name="name" required maxlength="100" value="<%= escapeHtml(c.get("name")) %>">
            <button name="action" value="rename">Rename</button>
            <button name="action" value="delete" class="delete">Delete</button>
        </form>
        <% } %>
    </section>
    <section>
        <h2>Department access</h2>
        <p>Assigned laboratory administrators can manage every resource in the department.</p>
        <% if (rows(request,"admins").isEmpty()) { %>
            <p>There are no active laboratory administrators.</p>
        <% } else { %>
        <form method="post">
            <input type="hidden" name="token" value="<%= token %>">
            <label>Laboratory administrator
                <select required name="user_id">
                    <% for (Map<String,String> a : rows(request,"admins")) { %>
                        <option value="<%= a.get("id") %>"><%= escapeHtml(a.get("name")) %></option>
                    <% } %>
                </select>
            </label>
            <label>Department
                <select required name="department_id">
                    <% for (Map<String,String> d : rows(request,"departments")) { %>
                        <option value="<%= d.get("id") %>"><%= escapeHtml(d.get("name")) %></option>
                    <% } %>
                </select>
            </label>
            <button name="action" value="assign">Assign</button>
        </form>
        <% } for (Map<String,String> a : rows(request,"assignments")) { %>
        <form method="post">
            <input type="hidden" name="token" value="<%= token %>">
            <input type="hidden" name="user_id" value="<%= a.get("user_id") %>">
            <input type="hidden" name="department_id" value="<%= a.get("department_id") %>">
            <span><%= escapeHtml(a.get("email")) %> &middot; <%= escapeHtml(a.get("department")) %></span>
            <button class="delete" name="action" value="revoke">Revoke</button>
        </form>
        <% } %>
    </section>
</main>
</body></html>
