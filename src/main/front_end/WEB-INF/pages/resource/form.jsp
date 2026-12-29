<%@ include file="header.jspf" %>
<% boolean edit = !row.isEmpty(); %>
<main class="registration">
    <h1><%= edit ? "Edit resource" : "Add resource" %></h1>
    <% if (rows(request,"departments").isEmpty() || rows(request,"categories").isEmpty()) { %>
        <p>A department assignment and a category are needed first. A system administrator can set these up.</p>
    <% } else if (factory == null) { %>
        <form method="get" action="<%= base %>create">
            <label>Resource type
                <select name="type">
                <% for (ResourceFactory choice : ResourceFactory.TYPES) { %>
                    <option><%= choice.type %></option>
                <% } %>
                </select>
            </label>
            <button>Continue</button>
        </form>
    <% } else { %>
    <h2><%= factory.type %></h2>
    <form method="post" enctype="multipart/form-data" action="<%= base %><%= edit ? "edit" : "create" %>">
        <input type="hidden" name="token" value="<%= token %>">
        <input type="hidden" name="type" value="<%= factory.type %>">
        <% if (edit) { %><input type="hidden" name="id" value="<%= row.get("id") %>"><% } %>
        <label>Name <input required name="name" maxlength="150" value="<%= escapeHtml(row.get("name")) %>"></label>
        <label>Description <textarea required name="description" maxlength="4000"><%= escapeHtml(row.get("description")) %></textarea></label>
        <label>Department
            <select required name="department_id">
            <% for (Map<String,String> d : rows(request,"departments")) { %>
                <option value="<%= d.get("id") %>" <%= d.get("id").equals(row.get("department_id")) ? "selected" : "" %>><%= escapeHtml(d.get("name")) %></option>
            <% } %>
            </select>
        </label>
        <label>Category
            <select required name="category_id">
            <% for (Map<String,String> c : rows(request,"categories")) { %>
                <option value="<%= c.get("id") %>" <%= c.get("id").equals(row.get("category_id")) ? "selected" : "" %>><%= escapeHtml(c.get("name")) %></option>
            <% } %>
            </select>
        </label>
        <label>Location <input required name="location" maxlength="150" value="<%= escapeHtml(row.get("location")) %>"></label>
        <% boolean room = factory.type.equals("Meeting room"); %>
        <label><%= room ? "Seating capacity" : "Capacity (optional)" %>
            <input type="number" min="1" name="capacity" <%= room ? "required" : "" %> value="<%= escapeHtml(row.get("capacity")) %>">
        </label>
        <label>Opens <input type="time" required name="opens_at" value="<%= row.getOrDefault("opens_at","09:00") %>"></label>
        <label>Closes <input type="time" required name="closes_at" value="<%= row.getOrDefault("closes_at","17:00") %>"></label>
        <% for (ResourceFactory.Field field : factory.fields) { %>
            <label><%= field.label() %>
            <% if (field.limit() > 150) { %>
                <textarea required name="<%= field.key() %>" maxlength="<%= field.limit() %>"><%= escapeHtml(row.get(field.key())) %></textarea>
            <% } else { %>
                <input required name="<%= field.key() %>" maxlength="<%= field.limit() %>" value="<%= escapeHtml(row.get(field.key())) %>"
                    <%= field.key().equals("workstations") ? "type='number' min='0'" : "" %>>
            <% } %>
            </label>
        <% } %>
        <% if (!row.getOrDefault("image_type","").isEmpty()) { %>
            <img src="<%= base %>image?id=<%= row.get("id") %>" alt="Current resource">
            <label><span><input type="checkbox" name="remove"> Remove current image</span></label>
        <% } %>
        <label>Image (optional PNG or JPEG, up to 5 MB and 16 megapixels)
            <input type="file" name="image" accept="image/png,image/jpeg">
        </label>
        <button>Save resource</button>
    </form>
    <% } %>
</main>
</body></html>
