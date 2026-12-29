package controller;

import filter.SessionKeys;
import jakarta.servlet.*;
import jakarta.servlet.annotation.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.sql.*;
import java.util.*;
import model.DatabaseConnection;
import model.User;
import model.resource.*;
import model.resource.factory.ResourceFactory;

@WebServlet("/resource/*")
@MultipartConfig(maxFileSize = ResourceImage.LIMIT, maxRequestSize = ResourceImage.LIMIT + 262144)
public final class ResourceServlet extends HttpServlet {
    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse res) throws ServletException, IOException {
        handle(req, res, false);
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse res) throws ServletException, IOException {
        handle(req, res, true);
    }

    private void handle(HttpServletRequest req, HttpServletResponse res, boolean post)
            throws ServletException, IOException {
        req.setCharacterEncoding("UTF-8");
        String path = Objects.toString(req.getPathInfo(), "/list");
        var account = (User.Account) req.getAttribute("account");
        if (account == null) {
            res.sendError(403);
            return;
        }
        String page;
        try (var db = DatabaseConnection.getConnection()) {
            var catalog = new Catalog(db, account);
            req.setAttribute("system", catalog.system());
            req.setAttribute("manager", catalog.manager());
            if (post) {
                if (!catalog.manager()) throw new SecurityException();
                String destination = write(req, db, catalog, path);
                res.sendRedirect(req.getContextPath() + "/resource/" + destination);
                return;
            }
            switch (path) {
                case "/", "/list", "/manage" -> {
                    if (path.equals("/manage") && !catalog.manager()) throw new SecurityException();
                    req.setAttribute("resources", catalog.list("1".equals(req.getParameter("available"))));
                    page = "list";
                }
                case "/details", "/edit", "/create" -> {
                    boolean editing = !path.equals("/details");
                    if (editing && !catalog.manager()) throw new SecurityException();
                    Map<String,String> row = path.equals("/create") ? Map.of()
                            : catalog.details(ResourceFactory.id(req.getParameter("id")));
                    req.setAttribute("row", row);
                    String type = row.getOrDefault("type", req.getParameter("type"));
                    if (type != null) req.setAttribute("factory", ResourceFactory.forType(type));
                    if (editing) {
                        req.setAttribute("departments", catalog.departments());
                        req.setAttribute("categories", catalog.categories());
                    }
                    page = editing ? "form" : "details";
                }
                case "/categories" -> {
                    if (!catalog.system()) throw new SecurityException();
                    req.setAttribute("categories", catalog.categories());
                    req.setAttribute("departments", catalog.departments());
                    req.setAttribute("admins", catalog.admins());
                    req.setAttribute("assignments", catalog.assignments());
                    page = "categories";
                }
                case "/image" -> {
                    var image = catalog.image(ResourceFactory.id(req.getParameter("id")));
                    res.setHeader("X-Content-Type-Options", "nosniff");
                    res.setContentType(image.mime());
                    res.getOutputStream().write(image.bytes());
                    return;
                }
                default -> throw new NoSuchElementException();
            }
        } catch (SecurityException e) {
            res.setStatus(403);
            req.setAttribute("error", post ? "You cannot make this change. Check your assignment or reload the form."
                    : "This page is for administrators. To request a resource, open Resources and select an item.");
            page = "error";
        } catch (NoSuchElementException e) {
            res.setStatus(404);
            req.setAttribute("error", "This resource is missing or outside your department.");
            page = "error";
        } catch (IllegalArgumentException e) {
            res.setStatus(400);
            req.setAttribute("error", e.getMessage());
            page = "error";
        } catch (SQLIntegrityConstraintViolationException e) {
            res.setStatus(409);
            req.setAttribute("error", e.getErrorCode() == 1062
                    ? "That category, serial number or assignment already exists."
                    : "Check the selected records. Records still in use cannot be deleted.");
            page = "error";
        } catch (SQLException e) {
            log("Resource operation failed", e);
            res.sendError(503);
            return;
        }
        req.getRequestDispatcher("/WEB-INF/pages/resource/" + page + ".jsp").forward(req, res);
    }

    private String write(HttpServletRequest req, Connection db, Catalog catalog, String path)
            throws SQLException, IOException {
        ResourceImage image = null;
        if (path.equals("/create") || path.equals("/edit")) {
            try {
                image = ResourceImage.read(req.getPart("image"));
            } catch (IllegalStateException | ServletException e) {
                throw new IllegalArgumentException("Use the upload form with one image up to 5 MB.");
            }
        }
        String token = req.getParameter("token");
        if (token == null || !token.equals(req.getSession().getAttribute(SessionKeys.FORM_TOKEN))) {
            throw new SecurityException();
        }
        Map<String,String> form = new HashMap<>();
        req.getParameterMap().forEach((key, values) -> form.put(key, values[0]));
        db.setAutoCommit(false);
        try {
            String destination;
            switch (path) {
                case "/create", "/edit" -> {
                    var factory = ResourceFactory.forType(form.get("type"));
                    Long id = path.equals("/edit") ? ResourceFactory.id(form.get("id")) : null;
                    long saved = catalog.save(id, factory.create(form), image, form.containsKey("remove"));
                    destination = "details?id=" + saved;
                }
                case "/categories" -> {
                    catalog.configure(form);
                    destination = "categories";
                }
                case "/activate", "/deactivate", "/unavailable", "/delete" -> {
                    long id = ResourceFactory.id(form.get("id"));
                    catalog.change(id, path);
                    destination = path.equals("/delete") ? "manage" : "details?id=" + id;
                }
                default -> throw new NoSuchElementException();
            }
            db.commit();
            return destination;
        } catch (SQLException | RuntimeException e) {
            db.rollback();
            throw e;
        }
    }
}
