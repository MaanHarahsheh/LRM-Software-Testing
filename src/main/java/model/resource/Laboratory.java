package model.resource;

import java.util.Map;

public final class Laboratory extends Resource {
    public static final String TYPE = "Laboratory";

    public Laboratory(Fields fields, Map<String, String> details) {
        super(fields, TYPE, details);
    }
}
