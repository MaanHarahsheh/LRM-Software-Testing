package model.resource.factory;

import java.util.Map;
import model.resource.Laboratory;

public final class LaboratoryFactory extends ResourceFactory {
    public LaboratoryFactory() {
        super(Laboratory.TYPE,
                new Field("lab_number", "Laboratory number", 150),
                new Field("supervisor", "Supervisor", 150),
                new Field("workstations", "Available workstations", 10),
                new Field("activities", "Supported activities", 4000));
    }

    @Override
    public Laboratory create(Map<String, String> input) {
        return new Laboratory(common(input), details(input));
    }
}
