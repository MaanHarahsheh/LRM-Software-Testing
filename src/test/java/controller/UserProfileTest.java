/*
 * Maan - R03
 * Checks that profile edits affect only the signed-in account.
 * Verifies stored values after invalid edits and checks that a stale
 * update leaves the profile unchanged and reports a version conflict.
 */
package controller;

import DTO.UserDTO;
import model.TestAccounts;
import model.User;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import support.Web;

import static org.junit.Assert.*;

public class UserProfileTest {
    private final UserServlet servlet = Web.servlet();
    private final Web web = new Web("/account");
    private TestAccounts db;
    private User.Account actor;

    @Before
    public void prepareProfile() throws Exception {
        db = new TestAccounts();
        actor = db.student();
        web.signIn(actor);
        web.attributes.put("account", actor);
        web.profile(db.email, db.universityId);
        web.form.put("fullName", "Updated user");
    }

    @After
    public void cleanup() throws Exception {
        if (db != null) {
            db.close();
        }
    }

    private void assertSavedProfile() throws Exception {
        assertEquals("/L.R.M/user/account?saved=1", web.redirect);
        UserDTO expected = new UserDTO(web.form.get("fullName").strip(),
                web.form.get("email").strip().toLowerCase(java.util.Locale.ROOT),
                web.form.get("universityId").strip(), Long.parseLong(web.form.get("facultyId")),
                Long.parseLong(web.form.get("departmentId")));
        assertEquals(expected, User.profile(actor.id()));
        assertTrue(User.isCurrent(actor));
    }

    private void assertProfileUnchanged() throws Exception {
        assertNull(web.redirect);
        assertEquals(db.profile(), User.profile(actor.id()));
        if (web.status == 400 || web.status == 409) {
            assertEquals("/WEB-INF/pages/user/account.jsp", web.forward);
            assertNotNull(web.attributes.get("error"));
            assertNotNull(web.attributes.get("profile"));
        }
    }

    @Test
    public void changesOnlyVerifiedAccount() throws Exception {
        User.Account other = db.otherStudent();
        UserDTO originalPeer = User.profile(other.id());
        web.form.put("targetId", Long.toString(other.id()));
        web.form.put("role", User.SYSTEM_ADMIN);
        web.form.put("fullName", "  Edited  ");
        web.form.put("facultyId", "2");
        web.form.put("departmentId", "4");
        web.form.put("email", db.emailOfLength(90).toUpperCase(java.util.Locale.ROOT));

        web.submit(servlet);

        assertEquals(302, web.status);
        assertSavedProfile();
        assertEquals(originalPeer, User.profile(other.id()));
        servlet.doGet(web.request, web.response);
        assertEquals(User.profile(actor.id()), web.attributes.get("profile"));
        assertEquals("/WEB-INF/pages/user/account.jsp", web.forward);
    }

    @Test
    public void refusesMalformedEmail() throws Exception {
        web.form.put("email", "plain");
        web.submit(servlet);
        assertEquals(400, web.status);
        assertProfileUnchanged();
    }

    @Test
    public void refusesDuplicateEmail() throws Exception {
        User.Account peer = db.otherStudent();
        UserDTO before = User.profile(peer.id());
        web.form.put("email", before.email());

        web.submit(servlet);

        assertEquals(409, web.status);
        assertProfileUnchanged();
        assertEquals(before, User.profile(peer.id()));
    }

    @Test
    public void refusesMismatchedToken() throws Exception {
        web.form.put("token", "incorrect");

        web.submit(servlet);

        assertEquals(403, web.status);
        assertProfileUnchanged();
    }

    @Test
    public void missingAccountDuringRead() throws Exception {
        web.attributes.put("account", new User.Account(Long.MAX_VALUE, "Student", 7));
        servlet.doGet(web.request, web.response);
        assertEquals(404, web.status);
        assertNull(web.forward);
    }

    @Test
    public void reportsStaleVersionConflict() throws Exception {
        // Arrange: the stored version is 7.
        web.attributes.put("account", new User.Account(actor.id(), actor.role(), 6L));

        web.submit(servlet);

        assertEquals(400, web.status);
        assertProfileUnchanged();
        String error = (String) web.attributes.get("error");
        assertNotNull(error);
        String message = error.toLowerCase(java.util.Locale.ROOT);
        assertTrue("Expected a version conflict, got: " + error,
                !message.contains("department") && (message.contains("version conflict")
                        || message.contains("outdated") || message.contains("changed")
                        || message.contains("stale") || message.contains("modified")));
    }

    @Test
    public void rejectsNameAt151() throws Exception {
        web.form.put("fullName", "x".repeat(151));

        web.submit(servlet);

        assertEquals(400, web.status);
        assertProfileUnchanged();
    }

    @Test
    public void rejectsUniversityIdAt65() throws Exception {
        web.form.put("universityId", "x".repeat(65));

        web.submit(servlet);

        assertEquals(400, web.status);
        assertProfileUnchanged();
    }
}
