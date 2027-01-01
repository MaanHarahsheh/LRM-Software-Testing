/*
 * Maan - R04
 * Checks which requests can pass through the authentication filter.
 * Covers public routes, anonymous access to protected pages,
 * missing session attributes and outdated session versions.
 */
package filter;

import model.TestAccounts;
import model.User;
import org.junit.Test;
import support.Web;

import static org.junit.Assert.*;

public class AuthenticationFilterTest {
    private final Web web = new Web("/account");
    private final User.Account sample = new User.Account(8L, "Student", 7L);

    private void assertLoginRedirect(int expectedInvalidations) {
        assertEquals("/L.R.M/user/login", web.redirect);
        assertEquals("no-store", web.headers.get("Cache-Control"));
        assertEquals(expectedInvalidations, web.invalidations);
        assertEquals(0, web.calls);
        assertNull(web.attributes.get("account"));
    }

    @Test
    public void allowsPublicBareUserPath() throws Exception {
        web.path = null;

        web.authenticate(web.page);
        assertEquals("/WEB-INF/pages/test.jsp", web.forward);

        assertEquals(1, web.calls);
        assertEquals("no-store", web.headers.get("Cache-Control"));
        assertNull(web.redirect);
        assertNull(web.session);
    }

    // An anonymous request should stop locally, without waiting on an external service.
    @Test(timeout = 30000)
    public void protectsAnonymousAccount() throws Exception {
        web.authenticate(web.end);

        assertLoginRedirect(0);
    }

    @Test
    public void stopsMissingRole() throws Exception {
        web.signIn(sample);
        web.session.removeAttribute(SessionKeys.ROLE);

        web.authenticate(web.end);

        assertLoginRedirect(1);
        assertNull(web.session);
    }

    @Test
    public void revokesStaleVersion() throws Exception {
        try (TestAccounts db = new TestAccounts()) {
            web.signIn(db.student());
            web.session.setAttribute(SessionKeys.SESSION_VERSION, 6L);

            web.authenticate(web.end);

            assertLoginRedirect(1);
            assertNull(web.session);
        }
    }

    @Test
    public void allowsPublicUserRoot() throws Exception {
        web.path = "/";

        web.authenticate(web.page);
        assertEquals("/WEB-INF/pages/test.jsp", web.forward);

        assertEquals(1, web.calls);
        assertEquals("no-store", web.headers.get("Cache-Control"));
        assertNull(web.redirect);
        assertNull(web.session);
    }

    @Test
    public void stopsMissingId() throws Exception {
        web.signIn(sample);
        web.session.removeAttribute(SessionKeys.USER_ID);

        web.authenticate(web.end);

        assertLoginRedirect(0);
        assertNotNull(web.session);
    }

    @Test
    public void stopsMissingVersion() throws Exception {
        web.signIn(sample);
        web.session.removeAttribute(SessionKeys.SESSION_VERSION);

        web.authenticate(web.end);

        assertLoginRedirect(1);
        assertNull(web.session);
    }
}
