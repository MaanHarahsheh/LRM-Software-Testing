package model.resource;

import java.time.LocalTime;
import java.util.Map;

public abstract class Resource {
    public record Fields(String name, String description, String location, long departmentId,
                         long categoryId, Integer capacity, LocalTime opens, LocalTime closes) {}

    public final Fields fields;
    public final String type;
    public final Map<String, String> details;

    protected Resource(Fields fields, String type, Map<String, String> details) {
        this.fields = fields;
        this.type = type;
        this.details = Map.copyOf(details);
    }
}
