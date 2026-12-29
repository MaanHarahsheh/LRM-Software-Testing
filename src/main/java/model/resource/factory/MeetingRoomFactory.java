package model.resource.factory;

import java.util.Map;
import model.resource.MeetingRoom;

public final class MeetingRoomFactory extends ResourceFactory {
    public MeetingRoomFactory() {
        super(MeetingRoom.TYPE,
                new Field("room_number", "Room number", 150),
                new Field("facilities", "Available facilities", 4000));
    }

    @Override
    public MeetingRoom create(Map<String, String> input) {
        return new MeetingRoom(common(input), details(input));
    }
}
