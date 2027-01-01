/*
 * Laith - R06
 * Checks that the factory creates the selected resource type and
 * preserves its fields. Covers unknown types, required text lengths,
 * numeric limits, IDs and operating hours.
 */
package model.resource;

import java.util.*;
import model.resource.factory.ResourceFactory;
import org.junit.Test;
import static org.junit.Assert.*;

public class ResourceFactoryTest {
    // A fresh form for each case. Only rooms need a capacity.
    public static Map<String,String> form(String type) {
        var fields = new HashMap<>(Map.of("type", type, "name", " Atlas ", "description", "Teaching",
                "department_id", "1", "category_id", "1", "location", "West",
                "opens_at", "09:00", "closes_at", "17:00"));
        switch (type) {
            case "Laboratory" -> fields.putAll(Map.of("lab_number", "L7", "supervisor", "Lee",
                    "workstations", "0003", "activities", "Programming"));
            case "Computer workstation" -> fields.putAll(Map.of("specifications", "16 GB",
                    "software", "IDE", "operating_system", "Linux"));
            case "Scientific equipment" -> fields.putAll(Map.of("equipment_model", "M4",
                    "serial_number", "SN101", "instructions", "Read manual", "training", "Supervised"));
            case "Meeting room" -> fields.putAll(Map.of("room_number", "B12",
                    "facilities", "Projector", "capacity", "12"));
        }
        return fields;
    }

    private Resource create(Map<String,String> form) {
        return ResourceFactory.forType(form.get("type")).create(form);
    }

    // R06: ResourceFactory.forType, common, details and the four create methods.
    @Test public void createsSelectedType() { // 6.1.1-2, 6.3.1-2, 6.4.1
        Map.of("Laboratory", Laboratory.class, "Meeting room", MeetingRoom.class,
                "Computer workstation", Workstation.class, "Scientific equipment", Equipment.class)
                .forEach((type, expected) -> {
                    var input = form(type);
                    var resource = create(input);
                    assertEquals(expected, resource.getClass());
                    assertEquals("Atlas", resource.fields.name());
                    assertEquals(type.equals("Meeting room") ? Integer.valueOf(12) : null, resource.fields.capacity());
                    input.keySet().removeAll(List.of("name","description","location","type","opens_at",
                            "closes_at","department_id","category_id","capacity"));
                    input.replace("workstations", "3");
                    assertEquals(input, resource.details);
                });
        assertThrows(IllegalArgumentException.class, () -> create(form("Office")));
    }

    @Test public void requiredTextLengths() { // 6.2.1-3, 6.4.2
        for (String type : List.of("Laboratory","Meeting room","Computer workstation","Scientific equipment")) {
            for (String field : form(type).keySet()) {
                int limit = switch (field) {
                    case "name","location","lab_number","supervisor","room_number","operating_system",
                            "equipment_model","serial_number" -> 150;
                    case "description","activities","facilities","specifications","software",
                            "instructions","training" -> 4000;
                    default -> 0;
                };
                if (limit == 0) continue;
                var input = form(type);
                for (String bad : List.of("", "  ", "x".repeat(limit + 1))) {
                    input.put(field, bad);
                    assertThrows(field, IllegalArgumentException.class, () -> create(input));
                }
                for (int length : new int[]{1, limit}) {
                    String value = "x".repeat(length);
                    input.put(field, value);
                    var resource = create(input);
                    assertEquals(value, switch (field) {
                        case "name" -> resource.fields.name();
                        case "location" -> resource.fields.location();
                        case "description" -> resource.fields.description();
                        default -> resource.details.get(field);
                    });
                }
            }
        }
    }

    private void reject(String type, String field, String... values) {
        var input = form(type);
        for (String value : values) {
            input.put(field, value);
            assertThrows(field + "=" + value, IllegalArgumentException.class, () -> create(input));
        }
    }

    @Test public void countsAndIds() { // 6.1.4, 6.2.4-7, 6.4.1
        reject("Meeting room", "capacity", "", "0", "2.5", "2147483648");
        var room = form("Meeting room");
        room.put("capacity", "1");
        assertEquals(Integer.valueOf(1), create(room).fields.capacity());
        reject("Laboratory", "workstations", "-1", "x", "00000000001", "2147483648");
        var lab = form("Laboratory");
        lab.put("workstations", "0");
        assertEquals("0", create(lab).details.get("workstations"));
        lab.put("workstations", "0000000001");
        assertEquals("1", create(lab).details.get("workstations"));
        for (String key : List.of("department_id", "category_id")) reject("Laboratory", key, "0", "x");
        assertEquals(1, create(lab).fields.departmentId());
        assertEquals(1, create(lab).fields.categoryId());
    }

    @Test public void operatingHours() { // 6.1.5, 6.2.8
        reject("Laboratory", "closes_at", "08:59", "09:00", "25:00", "9am");
        var lab = form("Laboratory");
        lab.put("closes_at", "09:01");
        assertEquals("09:01", create(lab).fields.closes().toString());
    }
}
