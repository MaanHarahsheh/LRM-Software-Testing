/*
 * Maan - R04
 * Checks access to the user directory after authentication.
 * Verifies that an administrator can view the directory and that
 * a student or a request without an account receives HTTP 403.
 */
package filter;

import java.util.List;
import model.TestAccounts;
import model.User;
import org.junit.Test;
import support.Web;

import static org.junit.Assert.*;

public class AuthorizationFilterTest {
    private final Web web = new Web("/manage");
    private final AuthorizationFilter authorization = new AuthorizationFilter();

    @Test
    public void forbidsMissingAccount() throws Exception {
        authorization.doFilter(web.request, web.response, web.end);

        assertEquals(403, web.status);
        assertEquals(0, web.calls);
    }

    @Test
    public void opensDirectoryAfterBothFilters() throws Exception {
        try (TestAccounts db = new TestAccounts()) {
            User.Account admin = db.seed(User.SYSTEM_ADMIN, "APPROVED", false);
            web.signIn(admin);

            web.authenticateAndAuthorize(authorization, web.page);

            assertEquals(1, web.calls);
            assertEquals(200, web.status);
            assertEquals(admin, web.attributes.get("account"));
            assertEquals("/WEB-INF/pages/user/manage.jsp", web.forward);
            List<?> users = (List<?>) web.attributes.get("users");
            boolean foundAdmin = false;
            for (Object item : users) {
                User.DirectoryEntry entry = (User.DirectoryEntry) item;
                if (entry.id() == admin.id()) {
                    foundAdmin = true;
                    break;
                }
            }
            assertTrue("The signed-in admin should appear in the directory", foundAdmin);
        }
    }

    @Test
    public void deniesStudentUserDirectory() throws Exception {
        try (TestAccounts db = new TestAccounts()) {
            User.Account student = db.student();
            web.signIn(student);

            web.authenticateAndAuthorize(authorization, web.page);

            assertEquals("/user/manage", web.servletPath + web.path);
            assertEquals(student, web.attributes.get("account"));
            assertEquals(403, web.status);
            assertEquals(0, web.calls);
            assertNull(web.forward);
        }
    }
}
