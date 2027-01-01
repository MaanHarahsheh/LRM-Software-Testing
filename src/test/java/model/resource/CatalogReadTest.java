/*
 * Manaf - R16
 * Checks resource lists, details and images returned to each viewer.
 * Verifies access by role and department, availability filtering,
 * ordering of equal names and responses to missing or restricted items.
 */
package model.resource;

import java.util.*;
import java.util.regex.Pattern;
import model.S4Fixture;
import org.junit.*;
import static org.junit.Assert.*;

/** R16: check the rendered resource set, not just a successful status. */
public class CatalogReadTest extends S4Fixture {
    private static final Pattern LINK = Pattern.compile("<h2><a href=\"[^\"]*details[?]id=([0-9]+)\"");
    private static final byte[] PNG = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=");

    @Before public void setUpCatalog() throws Exception {
        update("INSERT INTO resource_maintenance VALUES(4,NOW()-INTERVAL 1 HOUR,NOW()+INTERVAL 1 HOUR)");
        update("UPDATE resources SET image=?, image_type='image/png' WHERE id IN (1,5)", PNG);
    }

    private void list(int user, String flag, Integer... ids) throws Exception {
        var page = login(user).get("/resource/list" + (flag == null ? "" : "?available=" + flag));
        page.expect(200);
        var actual = LINK.matcher(page.html()).results().map(m -> Integer.valueOf(m.group(1))).toList();
        assertEquals(List.of(ids), actual);
        if (actual.contains(4)) assertTrue(page.html().contains("Under Maintenance"));
        if (actual.isEmpty()) assertTrue(page.html().contains("No resources are currently available."));
        observed(page.status() + " / IDs " + actual);
    }

    @Test public void r16_01_studentAvailable() throws Exception { list(STUDENT, "1", 1); }
    @Test public void r16_02_studentAll() throws Exception { list(STUDENT, null, 1, 2, 3, 4); }
    @Test public void r16_03_facultyNonliteralFlag() throws Exception { list(FACULTY, "true", 1, 2, 3, 4); }
    @Test public void r16_04_managerUsesGrant() throws Exception { list(LAB, "1", 1); }
    @Test public void r16_05_otherGrant() throws Exception { list(OTHER, "1", 5); }
    @Test public void r16_06_systemAcrossDepartments() throws Exception { list(SYSTEM, "1", 1, 5); }
    @Test public void r16_07_emptyList() throws Exception {
        update("UPDATE resources SET status='Inactive' WHERE id=1");
        list(STUDENT, "1");
    }

    private void details(String id, int code) throws Exception {
        var r = login(STUDENT).get("/resource/details?id=" + id);
        r.expect(code);
        assertEquals(code == 200, r.html().contains("<h1>Atlas</h1>"));
        assertFalse(r.html().contains("East"));
        observed(r.status() + (code == 200 ? " / Atlas" : " / no details"));
    }

    @Test public void r16_08_zeroId() throws Exception { details("0", 400); }
    @Test public void r16_09_firstId() throws Exception { details("1", 200); }
    @Test public void r16_10_foreignDetails() throws Exception { details("5", 404); }
    @Test public void r16_11_missingDetails() throws Exception { details("99", 404); }

    private void image(int id, int code) throws Exception {
        var r = login(STUDENT).get("/resource/image?id=" + id);
        r.expect(code);
        if (code == 200) {
            assertArrayEquals(PNG, r.bytes());
            assertEquals("image/png", r.mime());
            assertEquals("nosniff", r.nosniff());
        } else {
            assertFalse(r.mime().startsWith("image/"));
            assertFalse(Arrays.equals(PNG, r.bytes()));
        }
        observed(r.status() + " / " + (code == 200 ? r.mime() + " / " + r.nosniff() : "no image"));
    }

    @Test public void r16_12_ownImage() throws Exception { image(1, 200); }
    @Test public void r16_13_foreignImage() throws Exception { image(5, 404); }
    @Test public void r16_14_absentImage() throws Exception { image(2, 404); }

    @Test public void r16_15_staleSession() throws Exception {
        var client = login(STUDENT);
        var stale = new Catalog(db, actor(STUDENT));
        update("UPDATE users SET session_version=1 WHERE id=1");
        assertTrue(stale.list(false).isEmpty());
        var r = client.get("/resource/list");
        r.redirect("/user/login");
        observed(r.status() + " / login, 0 scoped rows");
    }

    @Test public void r16_16_effectiveStatusEdges() throws Exception {
        // SET timestamp affects NOW() only for this JDBC session. No machine clock changes.
        maintenance(1, "10:00", "11:00");
        var catalog = new Catalog(db, actor(STUDENT));
        for (String clock : List.of("09:59:59", "10:00:00", "10:59:59", "11:00:00")) {
            boolean visible = clock.equals("09:59:59") || clock.equals("11:00:00");
            update("SET timestamp=UNIX_TIMESTAMP(?)", day + " " + clock);
            String now = scalar("SELECT DATE_FORMAT(NOW(),'%Y-%m-%d %H:%i:%s')");
            assertEquals(day + " " + clock, now);
            String status = catalog.details(1).get("effective_status");
            assertEquals(visible ? "Available" : "Under Maintenance", status);
            assertEquals(visible, catalog.list(true).stream().anyMatch(r -> "1".equals(r.get("id"))));
            observed(now + " / " + status + " / listed=" + visible);
        }
    }

    @Test public void r16_17_tieBreakById() throws Exception {
        room(6, 1, "Atlas", "Available");
        list(STUDENT, "0", 1, 6, 2, 3, 4);
    }

    @Test public void r16_18_revokedGrant() throws Exception {
        update("DELETE FROM resource_admins WHERE user_id=?", LAB);
        list(LAB, "1");
    }
}
