/*
 * Maan - R01
 * Checks the registration password limits with four parameterized cases.
 * Lengths 15 and 128 should create an account. Lengths 14 and 129
 * should return the form without adding a database record.
 */
package controller;

import filter.SessionKeys;
import model.TestAccounts;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameter;
import org.junit.runners.Parameterized.Parameters;
import support.Web;

import static org.junit.Assert.*;

@RunWith(Parameterized.class)
public class PasswordLengthTest {
    @Parameters(name = "{0} characters, accepted={1}")
    public static Object[][] data() {
        return new Object[][] {
            {14, false},
            {15, true},
            {128, true},
            {129, false}
        };
    }

    @Parameter(0)
    public int length;

    @Parameter(1)
    public boolean accepted;

    @Test
    public void checksRegistrationPasswordLength() throws Exception {
        try (TestAccounts db = new TestAccounts()) {
            // Arrange a valid form. Only the password length changes.
            Web web = new Web("/register");
            String password = "x".repeat(length);
            web.profile(db.email, db.universityId);
            web.form.put("password", password);
            web.form.put("accountType", "Student");
            int before = db.count();

            web.submit(Web.servlet());

            // Assert both the HTTP result and the database state.
            if (accepted) {
                assertEquals(302, web.status);
                assertEquals("/L.R.M/user/register", web.redirect);
                assertEquals(1, db.count());
                db.assertRegistration(db.email, password, "Student", "Test user", db.universityId);
                assertNull(web.session.getAttribute(SessionKeys.USER_ID));
            } else {
                assertEquals(400, web.status);
                assertEquals("/WEB-INF/pages/user/register.jsp", web.forward);
                assertNotNull(web.attributes.get("error"));
                assertNull(web.redirect);
                assertEquals(before, db.count());
            }
        }
    }
}
