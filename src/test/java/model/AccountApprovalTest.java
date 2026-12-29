package model;

import DTO.UserDTO;
import java.util.UUID;
import org.junit.Assume;
import org.junit.Test;
import static org.junit.Assert.*;

public class AccountApprovalTest {
    @Test public void registrationRequiresSystemAdminReview() throws Exception {
        Assume.assumeTrue(Boolean.getBoolean("lrm.integration"));
        String key = UUID.randomUUID().toString();
        try (var db = DatabaseConnection.getConnection();
             var statement = db.createStatement();
             var dept = statement.executeQuery("SELECT id,faculty_id FROM departments LIMIT 1");
             var cleanup = db.prepareStatement("DELETE FROM users WHERE university_id LIKE ?")) {
            assertTrue(dept.next());
            long department = dept.getLong(1);
            long faculty = dept.getLong(2);
            try {
                try (var insert = db.prepareStatement("""
                        INSERT INTO users(full_name,email,university_id,password_hash,department_id,role)
                        VALUES('Reviewer',?,?,'disabled',?,'System Administrator')
                        """)) {
                    insert.setString(1, key + "@example.test");
                    insert.setString(2, key + "-admin");
                    insert.setLong(3, department);
                    insert.executeUpdate();
                }
                var admin = new User.Account(find(key + "-admin").id(), User.SYSTEM_ADMIN, 0);
                for (String role : User.ACCOUNT_TYPES) {
                    String uid = key + "-" + role.charAt(0);
                    var profile = new UserDTO("Applicant", uid + "@example.test", uid, faculty, department);
                    assertEquals(User.Result.CREATED, User.register(profile, key, role));
                    var request = find(uid);
                    long id = request.id();
                    assertEquals("PENDING", request.approvalStatus());
                    assertEquals(role, request.requestedRole());
                    assertThrows(User.ApprovalRequired.class, () -> User.authenticate(profile.email(), key));
                    assertNull(User.authenticate(profile.email(), "incorrect"));
                    assertFalse(User.isCurrent(new User.Account(id, "Student", 0)));
                    assertFalse(User.manage(admin, id, "role", "Student"));
                    assertFalse(User.manage(admin, id, "unblock", ""));
                    assertTrue(User.manage(admin, id, "approve", ""));
                    assertFalse(User.manage(admin, id, "decline", ""));
                    assertEquals(role, User.authenticate(profile.email(), key).role());
                }
                String uid = key + "-denied";
                var denied = new UserDTO("Declined", uid + "@example.test", uid, faculty, department);
                User.register(denied, key, "Student");
                long id = find(uid).id();
                assertThrows(IllegalArgumentException.class, () -> User.manage(
                        User.authenticate(key + "-L@example.test", key), id, "approve", ""));
                assertTrue(User.manage(admin, id, "decline", ""));
                assertFalse(User.manage(admin, id, "approve", ""));
                assertThrows(User.ApprovalRequired.class, () -> User.authenticate(denied.email(), key));
            } finally {
                cleanup.setString(1, key + "-%");
                cleanup.executeUpdate();
            }
        }
    }

    private User.DirectoryEntry find(String uid) throws Exception {
        return User.listUsers().stream().filter(u -> uid.equals(u.universityId())).findFirst().orElseThrow();
    }
}
