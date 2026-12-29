package model.resource.factory;

import java.util.Map;
import model.resource.Equipment;

public final class EquipmentFactory extends ResourceFactory {
    public EquipmentFactory() {
        super(Equipment.TYPE,
                new Field("equipment_model", "Model", 150),
                new Field("serial_number", "Serial number", 150),
                new Field("instructions", "Usage instructions", 4000),
                new Field("training", "Required training or authorization", 4000));
    }

    @Override
    public Equipment create(Map<String, String> input) {
        return new Equipment(common(input), details(input));
    }
}
