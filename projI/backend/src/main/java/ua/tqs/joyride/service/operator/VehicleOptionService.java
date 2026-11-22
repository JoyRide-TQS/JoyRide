package ua.tqs.joyride.service.operator;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.dto.operator.VehicleOptionResponse;
import ua.tqs.joyride.entity.operator.EnergyType;
import ua.tqs.joyride.entity.operator.LicenceCategory;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.operator.VehicleType;
import ua.tqs.joyride.repository.operator.VehicleTypeRepository;

/**
 * The choices of the vehicle form (SCRUM-52), so the web UI never keeps its own copy of them: the vehicle types
 * stored on the platform, the energy types and the licence categories, each in the platform's order.
 */
@Service
@Transactional(readOnly = true)
public class VehicleOptionService {

    private final VehicleTypeRepository types;

    public VehicleOptionService(VehicleTypeRepository types) {
        this.types = types;
    }

    public List<VehicleOptionResponse> vehicleTypes() {
        return types.findAll().stream()
                .map(VehicleType::getType)
                .sorted(Comparator.naturalOrder())
                .map(type -> option(type, type.getLabel()))
                .toList();
    }

    public List<VehicleOptionResponse> energyTypes() {
        return Arrays.stream(EnergyType.values()).map(energy -> option(energy, energy.getLabel())).toList();
    }

    public List<VehicleOptionResponse> licenceCategories() {
        return Arrays.stream(LicenceCategory.values()).map(category -> option(category, category.getLabel())).toList();
    }

    private static VehicleOptionResponse option(Enum<?> value, String label) {
        return new VehicleOptionResponse(value.name(), label);
    }
}
