package model.resource.factory;

import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.*;
import model.resource.Resource;

public abstract class ResourceFactory {
    public record Field(String key, String label, int limit) {}

    public static final List<ResourceFactory> TYPES = List.of(
            new LaboratoryFactory(), new WorkstationFactory(), new EquipmentFactory(), new MeetingRoomFactory());

    public static ResourceFactory forType(String type) {
        return TYPES.stream().filter(f -> f.type.equals(type)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Choose a valid resource type."));
    }

    public final String type;
    public final List<Field> fields;

    protected ResourceFactory(String type, Field... fields) {
        this.type = type;
        this.fields = List.of(fields);
    }

    public abstract Resource create(Map<String, String> input);

    protected Resource.Fields common(Map<String, String> input) {
        String value = input.getOrDefault("capacity", "").strip();
        Integer capacity = value.isEmpty() ? null : number(value, "Capacity", 1);
        if (capacity == null && type.equals("Meeting room")) {
            throw new IllegalArgumentException("Enter the seating capacity.");
        }
        try {
            LocalTime opens = LocalTime.parse(required(input, "opens_at", "Opening time", 5));
            LocalTime closes = LocalTime.parse(required(input, "closes_at", "Closing time", 5));
            if (!opens.isBefore(closes)) {
                throw new IllegalArgumentException("Closing time must be after opening time.");
            }
            return new Resource.Fields(required(input, "name", "Name", 150),
                    required(input, "description", "Description", 4000),
                    required(input, "location", "Location", 150),
                    id(input.get("department_id")), id(input.get("category_id")), capacity, opens, closes);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Enter operating hours in HH:mm format.");
        }
    }

    protected Map<String, String> details(Map<String, String> input) {
        Map<String, String> values = new HashMap<>();
        for (Field field : fields) {
            String value = required(input, field.key(), field.label(), field.limit());
            if (field.key().equals("workstations")) {
                value = Integer.toString(number(value, field.label(), 0));
            }
            values.put(field.key(), value);
        }
        return values;
    }

    public static String required(Map<String, String> input, String key, String label, int limit) {
        String value = input.getOrDefault(key, "").strip();
        if (value.isEmpty() || value.length() > limit) {
            throw new IllegalArgumentException(label + " must contain 1 to " + limit + " characters.");
        }
        return value;
    }

    private static int number(String value, String label, int min) {
        try {
            int n = Integer.parseInt(value);
            if (n >= min) return n;
        } catch (NumberFormatException ignored) {}
        throw new IllegalArgumentException(label + " must be a whole number of at least " + min + ".");
    }

    public static long id(String value) {
        try {
            long n = Long.parseLong(value);
            if (n > 0) return n;
        } catch (NumberFormatException ignored) {}
        throw new IllegalArgumentException("Select a valid record.");
    }
}
