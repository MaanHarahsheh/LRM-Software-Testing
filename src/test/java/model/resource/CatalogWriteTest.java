/*
 * Laith - R06, R09
 * Checks how catalog writes handle errors and unauthorized changes.
 * Covers a missing generated key on creation, an unknown status action
 * and a status change attempted with an outdated account.
 */
package model.resource;

import java.lang.reflect.*;
import java.sql.*;
import javax.sql.rowset.RowSetProvider;
import model.DatabaseConnection;
import model.User;
import model.resource.factory.ResourceFactory;
import org.junit.*;
import static org.junit.Assert.*;

public class CatalogWriteTest {
    private Connection db;
    private final User.Account manager = new User.Account(777, User.SYSTEM_ADMIN, 0);
    private Resource room;

    // Opt in only on a disposable local copy of init.sql named lrm_resource_test.
    @Before public void setUp() throws Exception {
        Assume.assumeTrue(Boolean.getBoolean("lrm.integration"));
        db = DatabaseConnection.getConnection();
        assertEquals("lrm_resource_test", db.getCatalog());
        db.setAutoCommit(false);
        try (var statement = db.createStatement()) {
            statement.executeUpdate("""
                    INSERT INTO users(id,full_name,email,university_id,password_hash,department_id,role)
                    VALUES(777,'Manager','manager@example.invalid','M777','disabled',1,'System Administrator')
                    """);
            statement.executeUpdate("INSERT INTO resource_categories(id,name) VALUES(777,'Room test')");
        }
        var form = ResourceFactoryTest.form("Meeting room");
        form.put("category_id", "777");
        room = ResourceFactory.forType("Meeting room").create(form);
    }

    @After public void tearDown() throws SQLException {
        if (db != null) {
            try (var connection = db) {
                if (!connection.getAutoCommit()) connection.rollback();
            }
        }
    }

    // R09: Catalog.change validates the action after locking the row.
    @Test public void unknownActionAndStaleAccount() throws SQLException { // 9.4.2-3
        var catalog = new Catalog(db, manager);
        long id = catalog.save(null, room, null, false);
        assertThrows(IllegalArgumentException.class, () -> catalog.change(id, "/unknown"));
        var stale = new Catalog(db, new User.Account(777, User.SYSTEM_ADMIN, 1));
        assertThrows(SecurityException.class, () -> stale.change(id, "/activate"));
        assertEquals("Available", catalog.details(id).get("status"));
    }

    // R06: Keep the real insert but simulate a driver returning an empty key set.
    @Test public void missingGeneratedKey() { // 6.4.3
        var catalog = new Catalog(withoutKeys(Connection.class, db), manager);
        var error = assertThrows(SQLException.class, () -> catalog.save(null, room, null, false));
        assertEquals("Missing resource ID", error.getMessage());
    }

    private static <T> T withoutKeys(Class<T> type, T delegate) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> {
                    if (method.getName().equals("getGeneratedKeys"))
                        return RowSetProvider.newFactory().createCachedRowSet();
                    try {
                        Object result = method.invoke(delegate, args);
                        if (result instanceof PreparedStatement statement)
                            return withoutKeys(PreparedStatement.class, statement);
                        return result;
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                }));
    }
}
