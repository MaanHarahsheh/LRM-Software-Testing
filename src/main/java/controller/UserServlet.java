package controller;

import java.io.IOException;
import java.sql.SQLException;
import java.util.Locale;
import java.util.UUID;
import DTO.UserDTO;
import DTO.DepartmentDTO;
import filter.SessionKeys;
import model.Department;
import model.DemoAccounts;
import model.Faculty;
import model.User;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@WebServlet("/user/*")
public class UserServlet extends HttpServlet {
    private static final String FACULTIES = "/manage/faculties";

    @Override
    protected void doGet(HttpServletRequest request,HttpServletResponse response)throws ServletException, IOException {

        String path = request.getPathInfo();
        if ("/login".equals(path)) {
            var session = request.getSession();
            if (session.getAttribute(SessionKeys.USER_ID) != null) {
                response.sendRedirect(request.getContextPath() + "/user/account");
                return;
            }
            if (session.getAttribute(SessionKeys.FORM_TOKEN) == null) {
                session.setAttribute(SessionKeys.FORM_TOKEN, UUID.randomUUID().toString());
            }
            showLogin(request, response);
            return;
        }
        if ("/account".equals(path)) {
            showAccount(request, response);
            return;
        }
        if (FACULTIES.equals(path)) {
            showFaculties(request, response);
            return;
        }
        if ("/manage".equals(path)) {
            showUsers(request, response);
            return;
        }
        if ("/register".equals(path)) {
            var session = request.getSession(false);
            if (session != null && session.getAttribute("registrationComplete") instanceof String role) {
                request.setAttribute("registeredRole", role);
                session.removeAttribute("registrationComplete");
                request.setAttribute("success", true);
            }
            showForm(request, response);
            return;
        }
        if (path != null && !"/".equals(path)) {
            response.sendError("/logout".equals(path) ? 405 : 404);
            return;
        }

        //test path
        // Send data to the JSP
        request.setAttribute("message", "Servlet is working!");
        // Forward the request to the JSP
        request.getRequestDispatcher("/WEB-INF/pages/test.jsp").forward(request, response);
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)throws ServletException, IOException {
        request.setCharacterEncoding("UTF-8");
        String path = request.getPathInfo();
        if ("/login".equals(path) || "/logout".equals(path) || "/account".equals(path)|| "/manage".equals(path) || FACULTIES.equals(path)) {
            // Verify the form token before any account change.
            var session = request.getSession(false);
            String token = request.getParameter("token");
            if (session == null || token == null || !token.equals(session.getAttribute(SessionKeys.FORM_TOKEN))) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN);
                return;
            }
            if ("/logout".equals(path)) {
                session.invalidate();
                response.sendRedirect(request.getContextPath() + "/user/login");
            } else if ("/account".equals(path)) {
                updateAccount(request, response);
            } else if ("/manage".equals(path)) {
                manageUser(request, response);
            } else if (FACULTIES.equals(path)) {
                manageFaculties(request, response);
            } else {
                login(request, response);
            }
            return;
        }
        if (!"/register".equals(path)) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        UserDTO user = profileFields(request);
        try {
            // Keep the password out of the DTO.
            String accountType = field(request, "accountType");
            switch (User.register(user, request.getParameter("password"), accountType)) {
                case CREATED -> {
                    // Redirect so refreshing the confirmation cannot repeat the insert.
                    request.getSession().setAttribute("registrationComplete", accountType);
                    response.sendRedirect(request.getContextPath() + "/user/register");
                    return;
                }
                case DUPLICATE -> {
                    response.setStatus(409);
                    request.setAttribute("error", "That email or university ID is already registered.");
                }
                case INVALID_DEPARTMENT -> {
                    response.setStatus(400);
                    request.setAttribute("error", "Choose a department in your selected faculty.");
                }
            }
        } catch (IllegalArgumentException ex) {
            response.setStatus(400);
            request.setAttribute("error", ex.getMessage());
        } catch (SQLException ex) {
            log("Registration failed", ex);
            response.setStatus(503);
            request.setAttribute("error", "Registration is unavailable. Please try again later.");
        }
        showForm(request, response);
    }

    private boolean localDemo(HttpServletRequest request) {
        String host = request.getServerName();
        String address = request.getRemoteAddr();
        return DemoAccounts.enabled()
                && ("localhost".equalsIgnoreCase(host) || "127.0.0.1".equals(host) || "[::1]".equals(host))
                && ("127.0.0.1".equals(address) || "::1".equals(address) || "0:0:0:0:0:0:0:1".equals(address));
    }

    private void showLogin(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        request.setAttribute("localDemo", localDemo(request));
        request.getRequestDispatcher("/WEB-INF/pages/user/login.jsp").forward(request, response);
    }

    private void login(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        String email = field(request, "email").toLowerCase(Locale.ROOT);
        try {
            String demo = request.getParameter("demo");
            if (demo != null && !localDemo(request)) {
                response.sendError(403);
                return;
            }
            User.Account account = demo == null ? User.authenticate(email, request.getParameter("password"))
                    : DemoAccounts.login(demo);
            if (account != null) {
                // Replace the anonymous session before storing the verified identity.
                request.getSession().invalidate();
                var session = request.getSession();
                session.setAttribute(SessionKeys.USER_ID, account.id());
                session.setAttribute(SessionKeys.ROLE, account.role());
                session.setAttribute(SessionKeys.SESSION_VERSION, account.version());
                session.setAttribute(SessionKeys.FORM_TOKEN, UUID.randomUUID().toString());
                response.sendRedirect(request.getContextPath() + "/user/account");
                return;
            }
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            request.setAttribute("error", "Incorrect email or password.");
        } catch (User.ApprovalRequired ex) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            request.setAttribute("error", ex.getMessage());
        } catch (SQLException ex) {
            log("Login failed", ex);
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            request.setAttribute("error", "Login is unavailable. Please try again later.");
        }
        showLogin(request, response);
    }

    private void showForm(HttpServletRequest request, HttpServletResponse response)throws ServletException, IOException {
        if (request.getAttribute("success") == null) {
            try {
                request.setAttribute("choices", User.registrationChoices());
            } catch (SQLException ex) {
                log("Could not load registration options", ex);
                response.setStatus(503);
                request.setAttribute("error", "Registration is unavailable. Please try again later.");
            }
        }
        request.getRequestDispatcher("/WEB-INF/pages/user/register.jsp").forward(request, response);
    }

    private static UserDTO profileFields(HttpServletRequest request) {
        return new UserDTO(field(request, "fullName"), field(request, "email").toLowerCase(Locale.ROOT),field(request, "universityId"), selectedId(request, "facultyId"), selectedId(request, "departmentId"));
    }

    private void showAccount(HttpServletRequest request, HttpServletResponse response)throws ServletException, IOException {
        User.Account account = (User.Account) request.getAttribute("account");
        try {
            if (request.getAttribute("profile") == null) {
                UserDTO profile = User.profile(account.id());
                if (profile == null) {
                    response.sendError(404);
                    return;
                }
                request.setAttribute("profile", profile);
            }
            request.setAttribute("choices", User.registrationChoices());
        } catch (SQLException ex) {
            log("Profile unavailable", ex);
            response.sendError(503);
            return;
        }
        request.getRequestDispatcher("/WEB-INF/pages/user/account.jsp").forward(request, response);
    }

    private void updateAccount(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        User.Account account = (User.Account) request.getAttribute("account");
        UserDTO profile = profileFields(request);
        try {
            User.Result result = User.updateProfile(account, profile);
            if (result == User.Result.UPDATED) {
                response.sendRedirect(request.getContextPath() + "/user/account?saved=1");
                return;
            }
            boolean duplicate = result == User.Result.DUPLICATE;
            response.setStatus(duplicate ? 409 : 400);
            request.setAttribute("error", duplicate ? "That email or university ID is already registered."
                    : "Choose a department in your selected faculty.");
        } catch (IllegalArgumentException ex) {
            response.setStatus(400);
            request.setAttribute("error", ex.getMessage());
        } catch (SQLException ex) {
            log("Could not update profile", ex);
            response.sendError(503);
            return;
        }
        request.setAttribute("profile", profile);
        showAccount(request, response);
    }

    private void showUsers(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        try {
            request.setAttribute("users", User.listUsers());
        } catch (SQLException ex) {
            log("Could not load users", ex);
            response.sendError(503);
            return;
        }
        request.getRequestDispatcher("/WEB-INF/pages/user/manage.jsp").forward(request, response);
    }

    private void manageUser(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        User.Account account = (User.Account) request.getAttribute("account");
        try {
            if (!User.manage(account, selectedId(request, "targetId"), field(request, "action"), field(request, "role"))) {
                response.sendError(409, "The account changed. Refresh the list and try again.");
                return;
            }
            response.sendRedirect(request.getContextPath() + "/user/manage");
            return;
        } catch (IllegalArgumentException ex) {
            response.setStatus(400);
            request.setAttribute("error", ex.getMessage());
        } catch (SQLException ex) {
            if (ex.getErrorCode() != 1451) {
                log("Could not manage account", ex);
                response.sendError(503);
                return;
            }
            response.setStatus(409);
            request.setAttribute("error", "This user has linked records. Block the account instead.");
        }
        showUsers(request, response);
    }

    private void showFaculties(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        try {
            request.setAttribute("faculties", Faculty.listAll());
        } catch (SQLException ex) {
            log("Could not load faculties", ex);
            response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            return;
        }
        request.getRequestDispatcher("/WEB-INF/pages/user/faculties.jsp").forward(request, response);
    }

    private void manageFaculties(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        String action = field(request, "action");
        long facultyId = selectedId(request, "facultyId");
        long departmentId = selectedId(request, "departmentId");
        try {
            boolean changed = switch (action) {
                case "createFaculty" -> Faculty.create(checkedName(request));
                case "renameFaculty" -> Faculty.rename(facultyId, checkedName(request));
                case "deleteFaculty" -> Faculty.delete(facultyId);
                case "createDepartment" -> Department.create(facultyId, checkedName(request));
                case "updateDepartment" -> Department.update(
                        new DepartmentDTO(departmentId, checkedName(request), facultyId));
                case "deleteDepartment" -> Department.delete(departmentId);
                default -> throw new IllegalArgumentException("Unknown management action.");
            };
            if (changed) {
                response.sendRedirect(request.getContextPath() + "/user" + FACULTIES);
                return;
            }
            response.setStatus(404);
            request.setAttribute("error", "The selected faculty or department could not be found.");
        } catch (IllegalArgumentException ex) {
            response.setStatus(400);
            request.setAttribute("error", ex.getMessage());
        } catch (SQLException ex) {
            // MySQL checks unique keys and relationships even during simultaneous edits.
            String message = switch (ex.getErrorCode()) {
                case 1062 -> action.endsWith("Faculty") ? "A faculty already has that name."
                        : "That department name already exists in the selected faculty.";
                case 1451 -> action.equals("deleteFaculty") ? "Move or delete the linked departments first."
                        : "This department still has linked records. Reassign them before deleting it.";
                case 1452 -> "Choose an existing faculty.";
                default -> null;
            };
            if (message == null) {
                log("Could not save faculty or department", ex);
                response.sendError(503);
                return;
            }
            response.setStatus(409);
            request.setAttribute("error", message);
        }
        showFaculties(request, response);
    }

    private static String checkedName(HttpServletRequest request) {
        String name = field(request, "name");
        if (name.isBlank() || name.length() > 150) {
            throw new IllegalArgumentException("Enter a name between 1 and 150 characters.");
        }
        return name;
    }

    private static String field(HttpServletRequest request, String name) {
        String value = request.getParameter(name);
        return value == null ? "" : value.strip();
    }

    private static long selectedId(HttpServletRequest request, String name) {
        try {
            return Long.parseLong(field(request, name));
        } catch (NumberFormatException ex) {
            return 0;
        }
    }
}
