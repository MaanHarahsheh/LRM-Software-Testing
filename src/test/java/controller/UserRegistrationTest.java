/*
 * Maan - R01
 * Checks that a valid registration creates exactly one pending account.
 * Verifies that duplicate emails, invalid faculty or department choices
 * and requests for an administrator role are rejected.
 */
package controller;

import model.TestAccounts;
import model.User;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import support.Web;

import static org.junit.Assert.*;

public class UserRegistrationTest {
    private final UserServlet servlet = Web.servlet();
    private final Web web = new Web("/register");
    private TestAccounts db;

    @Before
    public void setUp() throws Exception {
        db = new TestAccounts();
        web.profile(db.email, db.universityId);
        web.form.put("password", TestAccounts.PASSWORD);
        web.form.put("accountType", "Student");
    }

    @After
    public void cleanup() throws Exception {
        if (db != null) {
            db.close();
        }
    }

    private void assertPendingAccount() throws Exception {
        assertEquals("/L.R.M/user/register", web.redirect);
        assertEquals(1, db.count());
        db.assertRegistration(web.form.get("email").strip().toLowerCase(java.util.Locale.ROOT),
                web.form.get("password"), web.form.get("accountType"),
                web.form.get("fullName"), web.form.get("universityId"));
        assertNull(web.session.getAttribute(filter.SessionKeys.USER_ID));
    }

    private void assertRegistrationError(int expectedCount) throws Exception {
        assertEquals("/WEB-INF/pages/user/register.jsp", web.forward);
        assertNotNull(web.attributes.get("error"));
        assertNull(web.redirect);
        assertEquals(expectedCount, db.count());
    }

    @Test
    public void confirmsPendingRegistrationOnlyOnce() throws Exception {
        web.authenticate(web.page);
        assertEquals(1, web.calls);
        User.Choices choices = (User.Choices) web.attributes.get("choices");
        assertTrue(choices.departments().get(1L).containsKey(1L));
        assertTrue(choices.faculties().containsKey(1L));
        assertEquals("/WEB-INF/pages/user/register.jsp", web.forward);
        web.attributes.clear();
        web.forward = null;

        web.form.put("email", " " + db.email.toUpperCase(java.util.Locale.ROOT) + " ");

        web.submit(servlet);

        assertEquals(302, web.status);
        assertPendingAccount();

        // Opening the confirmation a second time must show the form again.
        servlet.doGet(web.request, web.response);
        assertEquals("Student", web.attributes.get("registeredRole"));
        assertEquals(Boolean.TRUE, web.attributes.get("success"));
        web.attributes.clear();
        servlet.doGet(web.request, web.response);
        assertNull(web.attributes.get("success"));
        assertNotNull(web.attributes.get("choices"));
    }

    @Test
    public void rejectsMismatchedPair() throws Exception {
        web.form.put("departmentId", "4");
        web.submit(servlet);
        assertEquals(400, web.status);
        assertRegistrationError(0);
    }

    @Test
    public void rejectsDuplicateEmail() throws Exception {
        db.student();
        web.form.put("universityId", db.universityId + "-new");

        web.submit(servlet);

        assertEquals(409, web.status);
        assertRegistrationError(1);
    }

    @Test
    public void rejectsMissingFaculty() throws Exception {
        web.form.remove("facultyId");

        web.submit(servlet);

        assertEquals(400, web.status);
        assertRegistrationError(0);
    }

    @Test
    public void rejectsAdminSignup() throws Exception {
        web.form.put("accountType", "System Administrator");

        web.submit(servlet);

        assertEquals(400, web.status);
        assertRegistrationError(0);
    }

    @Test
    public void rejectsDepartmentAt0() throws Exception {
        web.form.put("departmentId", "0");

        web.submit(servlet);

        assertEquals(400, web.status);
        assertRegistrationError(0);
    }
}
