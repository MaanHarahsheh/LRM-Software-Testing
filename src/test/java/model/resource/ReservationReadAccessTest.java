/*
 * Omar - R15
 * Checks which reservation pages students and laboratory administrators
 * can open. Verifies HTTP status codes and the destination JSP for
 * list, creation, management and history requests.
 */
package model.resource;

import static org.junit.Assert.*;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import model.User.Account;
import model.resource.ReservationTestSupport.Fixture;
import model.resource.ReservationTestSupport.ResponseCapture;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

/** R15: Read endpoints (GET /list, /manage, /history, /create) and role-based forwarding. */
public class ReservationReadAccessTest {
    private static Fixture fix;

    @BeforeClass
    public static void setupFixture() throws Exception {
        fix = Fixture.create();
    }

    @AfterClass
    public static void cleanupFixture() {
        if (fix != null) fix.cleanup();
    }

    private ResponseCapture get(String pathInfo, Account actor, Map<String, String> params) throws Exception {
        ResponseCapture out = new ResponseCapture();
        var servlet = ReservationTestSupport.newInitializedServlet(out);
        Map<String, Object> sessionAttrs = new HashMap<>();
        HttpSession session = (HttpSession) Proxy.newProxyInstance(
                HttpSession.class.getClassLoader(), new Class<?>[] { HttpSession.class },
                (p, m, a) -> switch (m.getName()) {
                    case "getId" -> "s3-get-session";
                    case "getAttribute" -> sessionAttrs.get(a[0]);
                    case "setAttribute" -> { sessionAttrs.put((String) a[0], a[1]); yield null; }
                    default -> null;
                });
        Map<String, Object> reqAttrs = new HashMap<>();
        reqAttrs.put("account", actor);
        Cookie[] cookies = { new Cookie("JSESSIONID", "s3-get-session") };
        HttpServletRequest req = (HttpServletRequest) Proxy.newProxyInstance(
                HttpServletRequest.class.getClassLoader(), new Class<?>[] { HttpServletRequest.class },
                (p, m, a) -> switch (m.getName()) {
                    case "getMethod" -> "GET";
                    case "getPathInfo" -> pathInfo;
                    case "getContextPath" -> "/L.R.M";
                    case "getCharacterEncoding" -> "UTF-8";
                    case "setCharacterEncoding" -> null;
                    case "getParameter" -> params.get(a[0]);
                    case "getParameterNames" -> Collections.enumeration(params.keySet());
                    case "getCookies" -> cookies;
                    case "getSession" -> session;
                    case "getAttribute" -> reqAttrs.get(a[0]);
                    case "setAttribute" -> { reqAttrs.put((String) a[0], a[1]); yield null; }
                    case "getRequestDispatcher" -> {
                        String target = (String) a[0];
                        yield (RequestDispatcher) Proxy.newProxyInstance(
                                RequestDispatcher.class.getClassLoader(), new Class<?>[] { RequestDispatcher.class },
                                (dp, dm, da) -> {
                                    if ("forward".equals(dm.getName())) out.forwardedTo = target;
                                    return null;
                                });
                    }
                    default -> null;
                });
        HttpServletResponse res = (HttpServletResponse) Proxy.newProxyInstance(
                HttpServletResponse.class.getClassLoader(), new Class<?>[] { HttpServletResponse.class },
                (p, m, a) -> switch (m.getName()) {
                    case "setStatus" -> { out.status = (Integer) a[0]; yield null; }
                    case "getStatus" -> out.status;
                    default -> null;
                });
        servlet.service(req, res);
        Object err = reqAttrs.get("error");
        out.errorMessage = err == null ? null : err.toString();
        return out;
    }

    @Test // R15-EP-01
    public void ep01_studentGetsListPage() throws Exception {
        ResponseCapture r = get("/list", fix.student1, Map.of());
        System.out.printf("[R15-EP-01] HTTP=%d fwd=%s%n", r.status, r.forwardedTo);
        assertEquals(200, r.status);
        assertEquals("/WEB-INF/pages/reservation/list.jsp", r.forwardedTo);
    }

    @Test // R15-EP-02
    public void ep02_studentGetsCreatePage() throws Exception {
        ResponseCapture r = get("/create", fix.student1, Map.of());
        System.out.printf("[R15-EP-02] HTTP=%d fwd=%s%n", r.status, r.forwardedTo);
        assertEquals(200, r.status);
        assertEquals("/WEB-INF/pages/reservation/create.jsp", r.forwardedTo);
    }

    @Test // R15-EP-03
    public void ep03_studentForbiddenFromManagePage() throws Exception {
        ResponseCapture r = get("/manage", fix.student1, Map.of());
        System.out.printf("[R15-EP-03] HTTP=%d fwd=%s%n", r.status, r.forwardedTo);
        assertEquals(403, r.status);
        assertEquals("/WEB-INF/pages/resource/error.jsp", r.forwardedTo);
    }

    @Test // R15-EP-04
    public void ep04_labAdminGetsManagePage() throws Exception {
        ResponseCapture r = get("/manage", fix.labAdminA, Map.of());
        System.out.printf("[R15-EP-04] HTTP=%d fwd=%s%n", r.status, r.forwardedTo);
        assertEquals(200, r.status);
        assertEquals("/WEB-INF/pages/reservation/manage.jsp", r.forwardedTo);
    }

    @Test // R15-EP-05
    public void ep05_labAdminForbiddenFromCreatePage() throws Exception {
        ResponseCapture r = get("/create", fix.labAdminA, Map.of());
        System.out.printf("[R15-EP-05] HTTP=%d fwd=%s%n", r.status, r.forwardedTo);
        assertEquals(403, r.status);
        assertEquals("/WEB-INF/pages/resource/error.jsp", r.forwardedTo);
    }

    @Test // R15-EP-06
    public void ep06_historyPageAccessibleForResource() throws Exception {
        ResponseCapture r = get("/history", fix.labAdminA, Map.of("resourceId", String.valueOf(fix.resA)));
        System.out.printf("[R15-EP-06] HTTP=%d fwd=%s%n", r.status, r.forwardedTo);
        assertEquals(200, r.status);
        assertEquals("/WEB-INF/pages/reservation/history.jsp", r.forwardedTo);
    }
}