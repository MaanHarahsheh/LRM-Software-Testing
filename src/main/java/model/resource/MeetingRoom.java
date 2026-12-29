package model.resource;

import java.util.Map;

public final class MeetingRoom extends Resource {
    public static final String TYPE = "Meeting room";

    public MeetingRoom(Fields fields, Map<String, String> details) {
        super(fields, TYPE, details);
    }
}
