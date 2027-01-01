/*
 * Maan - R01
 * Checks registration errors in the user model and servlet.
 * Verifies that the model rejects a whitespace-only password and
 * that missing database settings produce an HTTP 503 response.
 */
package model;

import DTO.UserDTO;
import controller.UserServlet;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;
import support.Web;

import static org.junit.Assert.*;

public class UserTest {
    private static String previousConfig;
    private final UserDTO valid = new UserDTO("Test user", "user@example.test", "U1", 1, 1);

    // Use a missing configuration to prove validation happens before database access.
    @BeforeClass
    public static void useMissingSettings() {
        previousConfig = Web.useMissingDatabaseConfig();
    }

    @AfterClass
    public static void restoreSettings() {
        Web.restoreDatabaseConfig(previousConfig);
    }

    @Test
    public void rejectsWhitespacePassword() {
        String spaces = " ".repeat(15);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> User.register(valid, spaces, "Student"));

        assertTrue(error.getMessage().contains("password"));
    }

    @Test
    public void mapsMissingSettingsToUnavailable() throws Exception {
        Web web = new Web("/register");
        web.profile(valid.email(), valid.universityId());
        web.form.put("accountType", "Student");
        web.form.put("password", TestAccounts.PASSWORD);
        UserServlet servlet = Web.servlet();

        web.submit(servlet);

        assertEquals(503, web.status);
        assertEquals("/WEB-INF/pages/user/register.jsp", web.forward);
        assertTrue(web.attributes.get("error").toString().contains("unavailable"));
    }
}
