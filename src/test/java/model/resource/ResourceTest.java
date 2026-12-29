package model.resource;

import static org.junit.Assert.*;
import java.time.LocalDateTime;
import java.util.*;
import model.DatabaseConnection;
import model.User;
import model.resource.factory.ResourceFactory;
import org.junit.Assume;
import org.junit.Test;

public class ResourceTest {
    private Map<String,String> example() {
        Map<String,String> form = new HashMap<>(Map.of(
                "name", "Example", "description", "Test resource", "department_id", "7",
                "category_id", "1", "location", "West", "opens_at", "09:00",
                "closes_at", "17:00", "capacity", "12"));
        form.putAll(Map.of("lab_number", "3", "supervisor", "Lee", "workstations", "24",
                "activities", "Programming", "operating_system", "Linux", "software", "Java IDE",
                "specifications", "16 GB RAM"));
        form.putAll(Map.of("equipment_model", "M4", "serial_number", "108",
                "instructions", "Read manual", "training", "Supervised training",
                "room_number", "21", "facilities", "Projector"));
        return form;
    }

    @Test public void factorySelectionAndFields() {
        var form = example();
        var expected = Map.of("Laboratory", Laboratory.class, "Computer workstation", Workstation.class,
                "Scientific equipment", Equipment.class, "Meeting room", MeetingRoom.class);
        expected.forEach((type, implementation) -> {
            var factory = ResourceFactory.forType(type);
            var resource = factory.create(form);
            assertEquals(implementation, resource.getClass());
            assertEquals(7, resource.fields.departmentId());
            for (var field : factory.fields) {
                assertEquals(form.get(field.key()), resource.details.get(field.key()));
                var missing = new HashMap<>(form);
                missing.remove(field.key());
                assertThrows(IllegalArgumentException.class, () -> factory.create(missing));
            }
        });
    }

    @Test public void invalidInput() {
        assertThrows(IllegalArgumentException.class, () -> ResourceFactory.forType("Unknown"));
        var form = example();
        var factory = ResourceFactory.forType("Meeting room");
        for (String invalid : List.of("", "three", "-1", "0", "2147483648")) {
            form.put("capacity", invalid);
            assertThrows(IllegalArgumentException.class, () -> factory.create(form));
        }
        form.put("capacity", "12");
        form.put("closes_at", "08:00");
        assertThrows(IllegalArgumentException.class, () -> factory.create(form));
    }

    // Opt in with a disposable MySQL schema initialized from database/init.sql.
    @Test public void bookingAndStatusUseTheSameRow() throws Exception {
        Assume.assumeTrue(Boolean.getBoolean("lrm.integration"));
        try (var db = DatabaseConnection.getConnection(); var s = db.createStatement()) {
            db.setAutoCommit(false);
            try {
                s.executeUpdate("""
                        INSERT INTO users(full_name,email,university_id,password_hash,department_id,role)
                        SELECT 'Test',UUID(),UUID(),'disabled',id,'System Administrator'
                        FROM departments ORDER BY id LIMIT 1
                        """);
                var form = example();
                try (var r = s.executeQuery("SELECT id,department_id FROM users WHERE id=LAST_INSERT_ID()")) {
                    assertTrue(r.next());
                    form.put("department_id", r.getString(2));
                    form.put("user", r.getString(1));
                }
                var account = new User.Account(Long.parseLong(form.get("user")), User.SYSTEM_ADMIN, 0);
                var catalog = new Catalog(db, account);
                s.executeUpdate("INSERT INTO resource_categories(name) VALUES(UUID())");
                try (var r = s.executeQuery("SELECT LAST_INSERT_ID()")) {
                    assertTrue(r.next());
                    form.put("category_id", r.getString(1));
                }
                var factory = ResourceFactory.forType("Computer workstation");
                long id = catalog.save(null, factory.create(form), null, false);
                var start = LocalDateTime.of(2030, 1, 2, 10, 0);
                var end = start.plusHours(2);
                assertEquals(id, catalog.lockForBooking(id, start, end).id());
                assertThrows(IllegalArgumentException.class,
                        () -> catalog.lockForBooking(id, start.minusHours(2), end));
                for (String action : List.of("/deactivate", "/unavailable")) {
                    catalog.change(id, action);
                    assertThrows(IllegalArgumentException.class, () -> catalog.lockForBooking(id, start, end));
                }
                catalog.change(id, "/activate");
                try (var insert = db.prepareStatement("INSERT INTO resource_maintenance VALUES (?,?,?)")) {
                    insert.setLong(1, id);
                    insert.setObject(2, start);
                    insert.setObject(3, end);
                    insert.executeUpdate();
                }
                assertThrows(IllegalArgumentException.class, () -> catalog.lockForBooking(id, start, end));
                assertEquals(id, catalog.lockForBooking(id, end, end.plusHours(1)).id());
            } finally {
                db.rollback();
            }
        }
    }
}
