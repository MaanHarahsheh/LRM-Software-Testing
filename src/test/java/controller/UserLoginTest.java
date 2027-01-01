/*
 * Maan - R02
 * Checks that a successful login replaces the anonymous session.
 * Covers invalid credentials, blocked or unapproved accounts,
 * input limits and attempts to use demo login remotely.
 */
package controller;

import filter.SessionKeys;
import jakarta.servlet.http.HttpSession;
import model.TestAccounts;
import model.User;
import org.junit.Before;
import org.junit.Test;
import support.Web;

import static org.junit.Assert.*;

public class UserLoginTest {
    private final UserServlet servlet = Web.servlet();
    private final Web web = new Web("/login");

    private HttpSession previous;

    @Before
    public void openForm() throws Exception {
        web.authenticate(web.end);
        assertEquals(1, web.calls);
        assertEquals("no-store", web.headers.get("Cache-Control"));
        assertNull(web.redirect);
        assertNull(web.session);

        servlet.doGet(web.request, web.response);
        assertEquals("/WEB-INF/pages/user/login.jsp", web.forward);
        String token = (String) web.session.getAttribute(SessionKeys.FORM_TOKEN);
        assertNotNull(token);
        web.form.put("token", token);
        web.form.put("password", TestAccounts.PASSWORD);
        web.form.put("email", "anonymous@example.test");
        web.forward = null;
        previous = web.session;
    }

    private void assertNewSession(User.Account expected) {
        assertEquals("/L.R.M/user/account", web.redirect);
        assertEquals(1, web.invalidations);
        assertNotSame(previous, web.session);
        assertEquals(expected.id(), web.session.getAttribute(SessionKeys.USER_ID));
        assertEquals(expected.role(), web.session.getAttribute(SessionKeys.ROLE));
        assertEquals(expected.version(), web.session.getAttribute(SessionKeys.SESSION_VERSION));
        Object fresh = web.session.getAttribute(SessionKeys.FORM_TOKEN);
        assertNotNull(fresh);
        assertNotEquals(web.form.get("token"), fresh);
    }

    private void assertStillAnonymous(String message) {
        assertSame(previous, web.session);
        assertNull(web.session.getAttribute(SessionKeys.USER_ID));
        assertNull(web.redirect);
        assertEquals("/WEB-INF/pages/user/login.jsp", web.forward);
        assertTrue(web.attributes.get("error").toString().contains(message));
    }

    @Test
    public void rotatesSessionAtMinimumPasswordLength() throws Exception {
        try (TestAccounts db = new TestAccounts()) {
            String address = db.email;
            String password = "x";
            User.Account actor = db.loginFixture(address, password);
            web.form.put("email", " " + address.toUpperCase(java.util.Locale.ROOT) + " ");
            web.form.put("password", password);
            assertEquals(1, password.length());

            web.submit(servlet);

            assertEquals(302, web.status);
            assertNewSession(actor);

            // Revisiting login with the new session should open the account.
            Web revisit = new Web("/login");
            revisit.session = web.session;
            servlet.doGet(revisit.request, revisit.response);
            assertEquals("/L.R.M/user/account", revisit.redirect);
        }
    }

    @Test
    public void deniesWrongPassword() throws Exception {
        try (TestAccounts db = new TestAccounts()) {
            db.student();
            web.form.put("email", db.email);
            web.form.put("password", "different");

            web.submit(servlet);

            assertEquals(401, web.status);
            assertStillAnonymous("Incorrect");

            // Reopening the form after a mistake keeps the original token.
            Web retry = new Web("/login");
            retry.session = web.session;
            servlet.doGet(retry.request, retry.response);
            assertEquals("/WEB-INF/pages/user/login.jsp", retry.forward);
            assertEquals(web.form.get("token"), retry.session.getAttribute(SessionKeys.FORM_TOKEN));
        }
    }

    @Test
    public void deniesBlocked() throws Exception {
        try (TestAccounts db = new TestAccounts()) {
            db.seed("Student", "APPROVED", true);
            web.form.put("email", " " + db.email.toUpperCase(java.util.Locale.ROOT) + " ");

            web.submit(servlet);

            assertEquals(401, web.status);
            assertStillAnonymous("Incorrect");
        }
    }

    @Test
    public void deniesPending() throws Exception {
        try (TestAccounts db = new TestAccounts()) {
            db.seed("Student", "PENDING", false);
            web.form.put("email", " " + db.email.toUpperCase(java.util.Locale.ROOT) + " ");

            web.submit(servlet);

            assertEquals(403, web.status);
            assertStillAnonymous("awaiting");
        }
    }

    @Test
    public void deniesDeclined() throws Exception {
        try (TestAccounts db = new TestAccounts()) {
            db.seed("Student", "DECLINED", false);
            web.form.put("email", " " + db.email.toUpperCase(java.util.Locale.ROOT) + " ");

            web.submit(servlet);

            assertEquals(403, web.status);
            assertStillAnonymous("declined");
        }
    }

    @Test
    public void oneCharacterEmailReachesLookup() throws Exception {
        // Arrange: a lookup will encounter missing database settings.
        String previousConfig = Web.useMissingDatabaseConfig();
        try {
            web.form.put("email", "");

            // Act and assert the control: empty input stops before lookup.
            web.submit(servlet);
            assertEquals(401, web.status);
            assertStillAnonymous("Incorrect");

            // Act with the smallest nonblank input.
            web.form.put("email", "x");
            web.submit(servlet);

            assertEquals(503, web.status);
            assertStillAnonymous("unavailable");
        } finally {
            Web.restoreDatabaseConfig(previousConfig);
        }
    }

    @Test
    public void refusesRemoteDemo() throws Exception {
        web.form.put("demo", "STUDENT");

        web.submit(servlet);

        assertEquals(403, web.status);
        assertSame(previous, web.session);
        assertNull(web.session.getAttribute(SessionKeys.USER_ID));
        assertNull(web.redirect);
        assertNull(web.forward);
    }

    @Test
    public void refusesMissingPassword() throws Exception {
        try (TestAccounts db = new TestAccounts()) {
            db.student();
            web.form.put("email", db.email);
            web.form.remove("password");

            web.submit(servlet);

            assertEquals(401, web.status);
            assertStillAnonymous("Incorrect");
        }
    }

    @Test
    public void rejectsEmailLength255() throws Exception {
        try (TestAccounts db = new TestAccounts()) {
            String address = db.emailOfLength(255);
            // Email exceeds the storage limit, so there is no matching account.
            web.form.put("email", address);
            assertEquals(255, address.length());

            web.submit(servlet);

            assertEquals(401, web.status);
            assertStillAnonymous("Incorrect");
        }
    }
}
