/*
 * Laith - R06-R10
 * Exercises resource management through authenticated HTTP requests.
 * Checks creation, edits, image uploads, status changes and deletion
 * against database records, including denied actions and SQL failures.
 */
package model;

import java.io.ByteArrayOutputStream;
import java.net.*;
import java.net.http.*;
import java.util.*;
import java.util.regex.Pattern;
import model.resource.Catalog;
import org.junit.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static model.resource.ResourceFactoryTest.form;
import static model.resource.ResourceImageTest.*;
import static org.junit.Assert.*;

/**
 * Run with -Dlrm.integration=true and -Dlrm.test.url=http://127.0.0.1:8080/L.R.M.
 * Point the application and tests at the same fresh lrm_resource_test copy of init.sql
 * using -Dlrm.db.config. Each test reads committed results on a new connection.
 */
public class ResourceServletTest {
    private static final String ROOT = System.getProperty("lrm.test.url");
    private static Session lab, system, other, student;
    private static byte[] original;

    private static class Session {
        private final HttpClient client = HttpClient.newBuilder()
                .cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL)).build();
        private final String token;

        Session(int user) throws Exception {
            String login = "token=" + token("/user/login") + "&email=u" + user + "%40example.edu&password=Test1234";
            var request = HttpRequest.newBuilder(URI.create(ROOT + "/user/login"))
                    .header("Content-Type","application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(login)).build();
            assertEquals(302, send(request).statusCode());
            token = token("/user/account");
        }

        private HttpResponse<String> send(HttpRequest request) throws Exception {
            return client.send(request, HttpResponse.BodyHandlers.ofString());
        }

        String get(String path) throws Exception {
            var response = send(HttpRequest.newBuilder(URI.create(ROOT + path)).build());
            assertEquals(path, 200, response.statusCode());
            return response.body();
        }

        private String token(String path) throws Exception {
            var match = Pattern.compile("name=\"token\" value=\"([^\"]+)\"").matcher(get(path));
            assertTrue(path, match.find());
            return match.group(1);
        }

        String post(String action, Map<String,String> input, byte[] file, int expected) throws Exception {
            var fields = new HashMap<>(input);
            fields.putIfAbsent("token", token);
            var body = new ByteArrayOutputStream();
            String boundary = UUID.randomUUID().toString();
            String part = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"";
            for (var field : fields.entrySet()) {
                body.write((part + field.getKey() + "\"\r\n\r\n" + field.getValue() + "\r\n").getBytes(UTF_8));
            }
            if (file != null) {
                body.write((part + "image\"; filename=\"test.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n").getBytes(UTF_8));
                body.write(file);
                body.write("\r\n".getBytes(UTF_8));
            }
            body.write(("--" + boundary + "--\r\n").getBytes(UTF_8));
            var response = send(HttpRequest.newBuilder(URI.create(ROOT + "/resource/" + action))
                    .header("Content-Type","multipart/form-data; boundary=" + boundary)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray())).build());
            assertEquals(action, expected, response.statusCode());
            if (expected != 302) return response.body();
            String location = response.headers().firstValue("Location").orElseThrow();
            if (action.equals("create")) {
                assertTrue(location, location.matches(".*/resource/details[?]id=[1-9][0-9]*"));
                return location.substring(location.lastIndexOf('=') + 1);
            }
            String page = action.equals("delete") ? "manage" : "details?id=" + input.get("id");
            assertTrue(location, location.endsWith("/resource/" + page));
            return location;
        }

        void action(String action, String id, int expected) throws Exception {
            post(action, Map.of("id",id), null, expected);
        }
    }

    private static void execute(String sql) throws Exception {
        try (var db = DatabaseConnection.getConnection(); var statement = db.createStatement()) {
            statement.executeUpdate(sql);
        }
    }

    private static String value(String sql) throws Exception {
        try (var db = DatabaseConnection.getConnection(); var statement = db.createStatement();
             var rows = statement.executeQuery(sql)) {
            return rows.next() ? rows.getString(1) : null;
        }
    }

    private String snapshot(String id) throws Exception {
        return value("SELECT CONCAT_WS('|',name,type,department_id,status,effective_status,"
                + "COALESCE(image_type,'none'),COALESCE(SHA2(image,256),'none'),location,category_id)"
                + " FROM resource_catalog WHERE id=" + Long.parseLong(id));
    }

    private void checkImage(String id, byte[] bytes, String mime) throws Exception {
        try (var db = DatabaseConnection.getConnection();
             var query = db.prepareStatement("SELECT image,image_type FROM resources WHERE id=?")) {
            query.setLong(1, Long.parseLong(id));
            try (var result = query.executeQuery()) {
                assertTrue(result.next());
                assertArrayEquals(bytes, result.getBytes(1));
                assertEquals(mime, result.getString(2));
            }
        }
    }

    @BeforeClass public static void fixtures() throws Exception {
        Assume.assumeTrue(Boolean.getBoolean("lrm.integration") && ROOT != null);
        assertTrue(ROOT.matches("http://(localhost|127[.]0[.]0[.]1):[0-9]+/[A-Za-z0-9._-]+"));
        assertEquals("lrm_resource_test", value("SELECT DATABASE()"));
        assertEquals("0", value("SELECT COUNT(*) FROM users"));
        String hash = PasswordHash.create("Test1234".toCharArray());
        int id = 0;
        for (String role : List.of(Catalog.LAB_ADMIN, User.SYSTEM_ADMIN, Catalog.LAB_ADMIN, "Student")) {
            id++;
            execute("INSERT INTO users(id,full_name,email,university_id,password_hash,department_id,role)"
                    + " VALUES (" + id + ",'Tester','u" + id + "@example.edu','U" + id + "','" + hash + "',1,'" + role + "')");
        }
        execute("INSERT INTO resource_admins VALUES(1,1),(1,2),(3,3)");
        execute("INSERT INTO resource_categories(id,name) VALUES(1,'Teaching')");
        // Reserve the lower ID boundary independently of auto-increment gaps from other tests.
        execute("""
                INSERT INTO resources(id,name,type,department_id,category_id,description,location,
                    opens_at,closes_at,lab_number,supervisor,workstations,activities)
                VALUES(1,'Atlas','Laboratory',1,1,'Teaching','West','09:00','17:00','L7','Lee',3,'Programming')
                """);
        lab = new Session(1);
        system = new Session(2);
        other = new Session(3);
        student = new Session(4);
        original = image("png", 2, 2);
    }

    private String createLab() throws Exception {
        return lab.post("create", form("Laboratory"), original, 302);
    }

    private Map<String,String> edit(String id) {
        var fields = form("Laboratory");
        fields.put("id", id);
        fields.put("name", "Updated");
        return fields;
    }

    // R06: ResourceServlet.write and Catalog.save
    @Test public void createTypes() throws Exception { // 6.1.1-3, 6.3.2-3
        for (String type : List.of("Meeting room","Computer workstation","Scientific equipment","Laboratory")) {
            var fields = form(type);
            fields.put("status","Inactive");
            String id = lab.post("create", fields, null, 302);
            assertEquals("Atlas|" + type + "|1|Available|Available|none|none|West|1", snapshot(id));
            String page = lab.get("/resource/details?id=" + id);
            assertTrue(page.contains(type));
            fields.replace("workstations","3");
            fields.replace("name","Atlas");
            fields.remove("status");
            try (var db = DatabaseConnection.getConnection()) {
                var catalog = new Catalog(db, new User.Account(1, Catalog.LAB_ADMIN, 0));
                var details = catalog.details(Long.parseLong(id));
                fields.forEach((key, expected) -> assertEquals(key, expected, details.get(key)));
                for (var field : model.resource.factory.ResourceFactory.forType(type).fields)
                    assertTrue(page.contains("<dd>" + fields.get(field.key()) + "</dd>"));
            }
        }
        String count = value("SELECT COUNT(*) FROM resources");
        var equipment = form("Scientific equipment");
        lab.post("create", equipment, null, 409);
        equipment.remove("serial_number");
        lab.post("create", equipment, null, 400);
        lab.post("create", form("Office"), null, 400);
        assertEquals(count, value("SELECT COUNT(*) FROM resources"));
    }

    // R07: Catalog.save checks the stored and submitted departments.
    @Test public void editAndTransfer() throws Exception { // 7.1.1-2, 7.3.1-2, 7.4.2-3
        String id = createLab();
        var fields = edit(id);
        lab.post("edit", fields, null, 302);
        assertTrue(snapshot(id).startsWith("Updated|Laboratory|1|"));
        checkImage(id, original, "image/png");
        fields.put("department_id","2");
        fields.put("remove","1");
        lab.post("edit", fields, null, 302);
        assertTrue(snapshot(id).startsWith("Updated|Laboratory|2|"));
        checkImage(id, null, null);
        byte[] jpeg = image("jpeg", 3, 3);
        system.post("edit", fields, jpeg, 302);
        checkImage(id, jpeg, "image/jpeg");
    }

    @Test public void refusedEdits() throws Exception { // 7.1.3-5, 7.4.1
        String id = createLab();
        String before = snapshot(id);
        var room = form("Meeting room");
        room.put("id", id);
        lab.post("edit", room, null, 400);
        assertEquals(before, snapshot(id));
        var transfer = edit(id);
        transfer.put("department_id","3");
        lab.post("edit", transfer, null, 403);
        assertEquals(before, snapshot(id));
        other.post("edit", transfer, null, 403);
        assertEquals(before, snapshot(id));
        var invalid = edit(id);
        invalid.put("category_id","999");
        lab.post("edit", invalid, null, 409);
        assertEquals(before, snapshot(id));
        lab.post("edit", edit("999"), null, 404);
    }

    // R08: distinguish validation inside ResourceImage.read from getPart errors.
    @Test public void uploads() throws Exception { // 8.1.5, 8.3.2, 8.4.2
        byte[] max = png(5242880);
        String id = lab.post("create", form("Laboratory"), max, 302);
        checkImage(id, max, "image/png");
        String before = snapshot(id);
        String error = lab.post("edit", edit(id), new byte[]{1,2,3}, 400);
        assertTrue(error.contains("valid PNG or JPEG"));
        assertEquals(before, snapshot(id));
        error = lab.post("edit", edit(id), png(5242881), 400);
        assertTrue(error.contains("Use the upload form"));
        assertEquals(before, snapshot(id));
    }

    // R07, R09, R10: ResourceFactory.id and edit field lengths.
    @Test public void lowerIdAndEditLengths() throws Exception { // 7.2.1-5, 9.2.1, 10.2.1
        for (String action : List.of("edit","deactivate","delete"))
            lab.post(action, edit("0"), null, 400);
        for (String key : List.of("name","location")) {
            for (int length : new int[]{0,1,150,151}) {
                String before = snapshot("1");
                var fields = edit("1");
                fields.put(key, "x".repeat(length));
                boolean valid = length == 1 || length == 150;
                lab.post("edit", fields, null, valid ? 302 : 400);
                if (valid) assertEquals(fields.get(key), value("SELECT " + key + " FROM resources WHERE id=1"));
                else assertEquals(before, snapshot("1"));
            }
        }
        lab.action("deactivate","1",302);
        assertEquals("Inactive", value("SELECT status FROM resources WHERE id=1"));
        lab.action("delete","1",302);
        assertNull(snapshot("1"));
    }

    private void status(String id, String base, String effective) throws Exception {
        assertEquals(base + "|" + effective, value("SELECT CONCAT(status,'|',effective_status)"
                + " FROM resource_catalog WHERE id=" + id));
        assertEquals(effective.equals("Available"),
                lab.get("/resource/list?available=1").contains("details?id=" + id + "\""));
    }

    private void maintenance(String id) throws Exception {
        execute("INSERT INTO resource_maintenance VALUES(" + id + ",NOW()-INTERVAL 1 HOUR,NOW()+INTERVAL 1 HOUR)");
    }

    // R09: Catalog.change and effective status during maintenance.
    @Test public void availability() throws Exception { // 9.1.1-4, 9.2.2, 9.3.1-2
        String id = createLab();
        lab.action("deactivate",id,302);
        status(id,"Inactive","Inactive");
        other.action("activate",id,403);
        status(id,"Inactive","Inactive");
        lab.action("activate",id,302);
        status(id,"Available","Available");
        system.action("unavailable",id,302);
        status(id,"Unavailable","Unavailable");
        maintenance(id);
        lab.action("activate",id,302);
        status(id,"Available","Under Maintenance");
    }

    // R09 and R10: ResourceServlet.handle, write and Catalog.lockManaged.
    @Test public void deniedActions() throws Exception { // 9.1.5-7, 9.4.1, 10.1.5-7, 10.4.1-2
        String id = createLab();
        String before = snapshot(id);
        for (String action : List.of("deactivate","delete")) {
            student.action(action,id,403);
            other.action(action,id,403);
            lab.action(action,"999",404);
            lab.action(action,"x",400);
            lab.post(action, Map.of(), null, 400);
            lab.post(action, Map.of("token","wrong","id",id), null, 403);
            assertEquals(before, snapshot(id));
        }
        lab.action("unknown",id,404);
        assertEquals(before, snapshot(id));
    }

    @Test public void sqlFailures() throws Exception { // 9.4.4, 10.4.4
        String id = createLab();
        String before = snapshot(id);
        for (String operation : List.of("UPDATE","DELETE")) {
            execute("CREATE TRIGGER fixture_failure BEFORE " + operation
                    + " ON resources FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Test failure'");
            try {
                lab.action(operation.equals("DELETE") ? "delete" : "deactivate",id,503);
                assertEquals(before, snapshot(id));
            } finally {
                execute("DROP TRIGGER fixture_failure");
            }
        }
    }

    // R10: Catalog.change and update. Vary one foreign key at a time.
    @Test public void protectedDeletion() throws Exception { // 10.1.1-4, 10.2.2-3, 10.3.1-3, 10.4.3
        for (String state : List.of("APPROVED","CANCELLED","maintenance","none")) {
            String id = createLab();
            if (state.equals("none")) {
                lab.action("delete",id,302);
                assertNull(snapshot(id));
                continue;
            }
            boolean period = state.equals("maintenance");
            if (period) maintenance(id);
            else execute("INSERT INTO reservations(user_id,resource_id,reservation_date,start_time,end_time,status)"
                    + " VALUES(4," + id + ",CURDATE(),'10:00','11:00','" + state + "')");
            String before = snapshot(id);
            lab.action("delete",id,409);
            assertEquals(before, snapshot(id));
            String table = period ? "resource_maintenance" : "reservations";
            assertEquals("1", value("SELECT COUNT(*) FROM " + table
                    + " t JOIN resources r ON r.id=t.resource_id WHERE r.id=" + id));
        }
    }
}
