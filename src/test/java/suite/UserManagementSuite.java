package suite;

import controller.PasswordLengthTest;
import controller.UserLoginTest;
import controller.UserLogoutTest;
import controller.UserProfileTest;
import controller.UserRegistrationTest;
import filter.AuthenticationFilterTest;
import filter.AuthorizationFilterTest;
import model.PasswordHashTest;
import model.UserTest;
import org.junit.runner.RunWith;
import org.junit.runners.Suite;

// The Users scope selects this suite. Normal Maven discovery selects the test classes directly.
@RunWith(Suite.class)
@Suite.SuiteClasses({
    UserRegistrationTest.class, PasswordLengthTest.class, UserTest.class,
    UserLoginTest.class, PasswordHashTest.class,
    UserProfileTest.class,
    AuthenticationFilterTest.class, AuthorizationFilterTest.class,
    UserLogoutTest.class
})
public class UserManagementSuite {
}
