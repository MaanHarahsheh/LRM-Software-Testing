package filter;

/** Attribute names the login controller and filters will use to access the same session data. */
public final class SessionKeys {
    /** Key for the authenticated user's database ID (Long). */
    public static final String USER_ID = "userId";
    /** Key for the authenticated user's account role (String). */
    public static final String ROLE = "role";
    public static final String SESSION_VERSION = "sessionVersion";
    public static final String FORM_TOKEN = "formToken";

    // Other classes refer to the constants directly, for example SessionKeys.USER_ID.
    private SessionKeys() {}
}
