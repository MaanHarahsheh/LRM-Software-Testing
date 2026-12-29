package model.resource;

import java.util.Map;

public final class Equipment extends Resource {
    public static final String TYPE = "Scientific equipment";

    public Equipment(Fields fields, Map<String, String> details) {
        super(fields, TYPE, details);
    }
}
