/*
 * Maan - R02
 * Checks password hashing and verification for login.
 * Verifies that fresh salts produce different hashes for the same
 * password and that a different password fails verification.
 */
package model;

import org.junit.Test;

import static org.junit.Assert.*;

public class PasswordHashTest {
    private final char[] password = TestAccounts.PASSWORD.toCharArray();

    @Test
    public void roundTripsWithFreshSalt() {
        String first = PasswordHash.create(password);
        String second = PasswordHash.create(password);
        assertNotEquals(first.split("\\$")[2], second.split("\\$")[2]);
        assertTrue(PasswordHash.verify(password, first));
        assertTrue(PasswordHash.verify(password, second));
        assertFalse(PasswordHash.verify("different".toCharArray(), first));
    }
}
