/*
 * Maan - R01-R05
 * Supplies servlet request, response and session doubles for user tests.
 * Simulates sign-in, form submissions and filter calls, and records
 * status codes, redirects, forwards and session invalidations.
 */
package support;

import controller.UserServlet;
import filter.AuthenticationFilter;
import filter.AuthorizationFilter;
import filter.SessionKeys;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import model.User;

/** Small doubles for the subset of Jakarta Servlet used here. Unexpected calls fail the test. */
public final class Web {
    public final Map<String, String> form = new HashMap<>();
    public final Map<String, Object> attributes = new HashMap<>();
    public final Map<String, String> headers = new HashMap<>();
    public String servletPath = "/user";
    public String path;
    public String method = "GET";
    public String redirect;
    public String forward;
    public int status = 200;
    public int calls;
    public int invalidations;
    public HttpSession session;
    public final HttpServletRequest request;
    public final HttpServletResponse response;
    public final FilterChain end = (req, res) -> calls++;

    // This endpoint records a visit and runs the actual servlet, just as the container would.
    public final FilterChain page = (input, output) -> {
        calls++;
        Web.servlet().service(input, output);
    };

    public Web(String path) {
        this.path = path;
        request = stub(HttpServletRequest.class, (name, args) -> switch (name) {
            case "getParameter" -> form.get(args[0]);
            case "getAttribute" -> attributes.get(args[0]);
            case "setAttribute" -> attributes.put((String) args[0], args[1]);
            case "getMethod" -> method;
            case "getContextPath" -> "/L.R.M";
            case "getServletPath" -> servletPath;
            case "getPathInfo" -> this.path;
            case "getSession" -> {
                // getSession(false) must never create a session.
                if (args.length == 0 || (boolean) args[0]) {
                    createSessionIfNeeded();
                }
                yield session;
            }
            case "getServerName" -> "example.test";
            case "getRemoteAddr" -> "192.0.2.1";
            case "setCharacterEncoding" -> null;
            case "getRequestDispatcher" -> dispatcher((String) args[0]);
            default -> throw new AssertionError(name);
        });
        response = stub(HttpServletResponse.class, (name, args) -> switch (name) {
            case "setHeader" -> headers.put((String) args[0], (String) args[1]);
            case "sendError", "setStatus" -> status = (int) args[0];
            case "sendRedirect" -> {
                status = 302;
                redirect = (String) args[0];
                yield null;
            }
            default -> throw new AssertionError(name);
        });
    }

    // The proxy implements only the few servlet operations these tests use.
    private interface Call {
        Object handle(String name, Object[] args);
    }

    private static <T> T stub(Class<T> type, Call handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> handler.handle(method.getName(), args == null ? new Object[0] : args)));
    }

    private RequestDispatcher dispatcher(String destination) {
        return stub(RequestDispatcher.class, (name, args) -> {
            if (!name.equals("forward")) throw new AssertionError(name);
            forward = destination;
            return null;
        });
    }

    private void createSessionIfNeeded() {
        if (session == null) {
            Map<String, Object> values = new HashMap<>();
            session = stub(HttpSession.class, (name, args) -> switch (name) {
                case "setAttribute" -> values.put((String) args[0], args[1]);
                case "getAttribute" -> values.get(args[0]);
                case "removeAttribute" -> values.remove(args[0]);
                case "invalidate" -> {
                    values.clear();
                    session = null;
                    invalidations++;
                    yield null;
                }
                default -> throw new AssertionError(name);
            });
        }
    }

    public void signIn(User.Account actor) {
        createSessionIfNeeded();
        session.setAttribute(SessionKeys.USER_ID, actor.id());
        session.setAttribute(SessionKeys.ROLE, actor.role());
        session.setAttribute(SessionKeys.SESSION_VERSION, actor.version());
        session.setAttribute(SessionKeys.FORM_TOKEN, "test-token");
        form.put("token", "test-token");
    }

    public void authenticate(FilterChain next) throws Exception {
        new AuthenticationFilter().doFilter(request, response, next);
    }

    // The second filter runs only if the first one accepts the session.
    public void authenticateAndAuthorize(AuthorizationFilter authorization, FilterChain next) throws Exception {
        authenticate((input, output) -> authorization.doFilter(input, output, next));
    }

    public void submit(UserServlet servlet) throws Exception {
        method = "POST";
        servlet.service((ServletRequest) request, response);
    }

    public void profile(String email, String universityId) {
        form.put("fullName", "Test user");
        form.put("email", email);
        form.put("universityId", universityId);
        form.put("facultyId", "1");
        form.put("departmentId", "1");
    }

    // Return the previous setting so a test can restore it even when an assertion fails.
    public static String useMissingDatabaseConfig() {
        String missingFile = "target/missing-" + java.util.UUID.randomUUID();
        return System.setProperty("lrm.db.config", missingFile);
    }

    public static void restoreDatabaseConfig(String previous) {
        if (previous == null) {
            System.clearProperty("lrm.db.config");
        } else {
            System.setProperty("lrm.db.config", previous);
        }
    }

    // GenericServlet normally logs through an initialized container. This double needs no server.
    public static UserServlet servlet() {
        return new UserServlet() {
            @Override public void log(String message, Throwable cause) { }
        };
    }
}
