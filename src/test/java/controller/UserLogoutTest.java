/*
 * Maan - R05
 * Checks that logout ends the session and protects the next request.
 * Covers missing or incorrect tokens, GET requests and logout
 * attempts without an active session.
 */
package controller;

import filter.SessionKeys;
import model.TestAccounts;
import model.User;
import org.junit.Test;
import support.Web;

import static org.junit.Assert.*;

public class UserLogoutTest {
    private final UserServlet servlet = Web.servlet();
    private final Web web = new Web("/logout");
    private final User.Account actor = new User.Account(5L, "Student", 7L);

    private void assertRefused(int status) {
        assertEquals(status, web.status);
        assertEquals(0, web.invalidations);
        assertEquals(actor.id(), web.session.getAttribute(SessionKeys.USER_ID));
        assertNull(web.redirect);
    }

    @Test
    public void logsOutAndBlocksNextRequest() throws Exception {
        try (TestAccounts db = new TestAccounts()) {
            User.Account student = db.student();
            web.signIn(student);
            web.method = "POST";

            web.authenticate(web.page);

            assertEquals(student, web.attributes.get("account"));
            assertEquals(302, web.status);
            assertEquals("/L.R.M/user/login", web.redirect);
            assertNull(web.session);
            assertEquals(1, web.invalidations);

            // The browser now has no session for its next protected request.
            Web next = new Web("/list");
            next.servletPath = "/resource";
            next.session = web.session;
            next.authenticate(next.end);
            assertEquals("/L.R.M/user/login", next.redirect);
            assertEquals(0, next.calls);
        }
    }

    @Test
    public void refusesMissingToken() throws Exception {
        web.signIn(actor);
        web.form.remove("token");

        web.submit(servlet);

        assertRefused(403);
    }

    @Test
    public void refusesWrongToken() throws Exception {
        web.signIn(actor);
        web.form.put("token", "wrong");

        web.submit(servlet);

        assertRefused(403);
    }

    @Test
    public void getCannotLogOut() throws Exception {
        web.signIn(actor);

        servlet.doGet(web.request, web.response);

        assertRefused(405);
    }

    @Test
    public void directPostRequiresSession() throws Exception {
        web.submit(servlet);

        assertEquals(403, web.status);
        assertNull(web.session);
        assertNull(web.redirect);
    }
}
