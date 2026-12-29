package model.resource.factory;

import java.util.Map;
import model.resource.Workstation;

public final class WorkstationFactory extends ResourceFactory {
    public WorkstationFactory() {
        super(Workstation.TYPE,
                new Field("specifications", "Computer specifications", 4000),
                new Field("software", "Installed software", 4000),
                new Field("operating_system", "Operating system", 150));
    }

    @Override
    public Workstation create(Map<String, String> input) {
        return new Workstation(common(input), details(input));
    }
}
