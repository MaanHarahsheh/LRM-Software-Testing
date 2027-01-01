/*
 * Manaf - R16-R20
 * Runs the five browsing, maintenance, approval, rejection and history
 * test classes together. Prepares an empty local MySQL schema and
 * starts embedded Tomcat for the suite's HTTP requests.
 */
package s4;

import controller.*;
import java.net.InetAddress;
import java.nio.file.*;
import java.sql.*;
import java.util.*;
import model.*;
import model.resource.*;
import model.reservation.ReservationHistoryTest;
import org.apache.catalina.startup.Tomcat;
import org.junit.*;
import org.junit.runner.RunWith;
import org.junit.runners.Suite;

/** Separate test build. No changes to the team's application or shared database. */
@RunWith(Suite.class)
@Suite.SuiteClasses({CatalogReadTest.class, MaintenanceTest.class, ReservationApprovalTest.class,
        ReservationRejectionTest.class, ReservationHistoryTest.class})
public class Student4SuiteTest {
    private static Tomcat server;
    private static Connection owner;
    private static boolean created;

    @BeforeClass public static void start() throws Exception {
        Path root = Path.of("..").toRealPath();
        Properties settings = new Properties();
        try (var reader = Files.newBufferedReader(Path.of(System.getProperty("lrm.db.config",
                "../database.local.properties")))) {
            settings.load(reader);
        }
        String url = settings.getProperty("db.url", "");
        if (!url.matches("jdbc:mysql://(127[.]0[.]0[.]1|localhost)(:[0-9]+)?/lrm_s4_test")) {
            throw new IllegalArgumentException("Use an empty local lrm_s4_test database only.");
        }
        System.setProperty("lrm.db.config", System.getProperty("lrm.db.config", "../database.local.properties"));
        owner = DatabaseConnection.getConnection();
        try (Statement s = owner.createStatement()) {
            Assert.assertEquals("lrm_s4_test", owner.getCatalog());
            try (var r = s.executeQuery("SELECT GET_LOCK('lrm_s4_test_suite', 0)")) {
                Assert.assertTrue("Another run is using the schema", r.next() && r.getInt(1) == 1);
            }
            try (var r = s.executeQuery("SHOW TABLES")) {
                Assert.assertFalse("The test database must be empty. No tables were changed.", r.next());
            }
            System.out.println("DB: " + owner.getMetaData().getDatabaseProductVersion()
                    + " / " + owner.getMetaData().getDriverVersion());
            String source = Files.readString(root.resolve("database/init.sql"));
            // Read only the schema section. Never run CREATE DATABASE, USE or the sample updates.
            String ddl = source.substring(source.indexOf("CREATE TABLE"), source.indexOf("-- Sample registration"));
            for (String part : ddl.replaceAll("(?m)^\\s*--.*$", "").split(";")) {
                String sql = part.strip();
                if (sql.isEmpty()) continue;
                if (!sql.startsWith("CREATE TABLE IF NOT EXISTS ") &&
                        !sql.startsWith("CREATE OR REPLACE VIEW resource_catalog ")) {
                    throw new IllegalStateException("Unexpected DDL. Check database/init.sql.");
                }
                s.execute(sql);
            }
            created = true;
        }

        server = new Tomcat();
        server.setBaseDir(Path.of("target", "tomcat").toAbsolutePath().toString());
        server.setPort(0);
        server.getConnector().setProperty("address", InetAddress.getByName("127.0.0.1").getHostAddress());
        var app = server.addWebapp("/L.R.M", root.resolve("src/main/front_end").toString());
        app.setParentClassLoader(Student4SuiteTest.class.getClassLoader());
        Tomcat.addServlet(app, "user", new UserServlet());
        Tomcat.addServlet(app, "resource", new ResourceServlet());
        Tomcat.addServlet(app, "reservation", new ReservationServlet());
        app.addServletMappingDecoded("/user/*", "user");
        app.addServletMappingDecoded("/resource/*", "resource");
        app.addServletMappingDecoded("/reservation/*", "reservation");
        server.start();
        Assert.assertTrue("Application failed to start", app.getState().isAvailable());
        S4Fixture.baseUrl = "http://127.0.0.1:" + server.getConnector().getLocalPort() + "/L.R.M";
    }

    @AfterClass public static void stop() throws Exception {
        S4Fixture.baseUrl = null;
        try {
            if (server != null) {
                server.stop();
                server.destroy();
            }
        } finally {
            if (owner != null) {
                try (var db = owner; var s = db.createStatement()) {
                    if (created) {
                        s.execute("DROP VIEW IF EXISTS resource_catalog");
                        s.execute("DROP TABLE IF EXISTS reservation_approval_history, reservations, "
                                + "resource_maintenance, resources, resource_admins, resource_categories, "
                                + "users, departments, faculties");
                    }
                }
            }
        }
    }
}
