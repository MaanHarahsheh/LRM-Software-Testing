package model.resource;

import java.util.Map;

public final class Workstation extends Resource {
    public static final String TYPE = "Computer workstation";

    public Workstation(Fields fields, Map<String, String> details) {
        super(fields, TYPE, details);
    }
}
