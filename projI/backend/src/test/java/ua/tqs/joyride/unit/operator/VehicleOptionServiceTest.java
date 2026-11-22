package ua.tqs.joyride.unit.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import ua.tqs.joyride.dto.operator.VehicleOptionResponse;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.operator.VehicleType;
import ua.tqs.joyride.repository.operator.VehicleTypeRepository;
import ua.tqs.joyride.service.operator.VehicleOptionService;

/**
 * The choices of the vehicle form (SCRUM-52): the web UI shows exactly these, with these labels, in this order.
 */
@ExtendWith(MockitoExtension.class)
class VehicleOptionServiceTest {

    @Mock
    private VehicleTypeRepository types;

    @InjectMocks
    private VehicleOptionService service;

    @Test
    void listsTheStoredVehicleTypesInThePlatformsOrder() {
        when(types.findAll()).thenReturn(List.of(type(VehicleCategory.TOURIST_TRAIN), type(VehicleCategory.TUKTUK),
                type(VehicleCategory.MOLICEIRO)));

        assertThat(service.vehicleTypes()).containsExactly(
                new VehicleOptionResponse("MOLICEIRO", "Moliceiro"),
                new VehicleOptionResponse("TUKTUK", "Tuk-tuk"),
                new VehicleOptionResponse("TOURIST_TRAIN", "Tourist train"));
    }

    @Test
    void listsEveryEnergyType() {
        assertThat(service.energyTypes()).containsExactly(
                new VehicleOptionResponse("ELECTRIC", "Electric"),
                new VehicleOptionResponse("DIESEL", "Diesel"),
                new VehicleOptionResponse("PETROL", "Petrol"),
                new VehicleOptionResponse("HYBRID", "Hybrid"));
    }

    @Test
    void listsEveryLicenceCategoryInTheOrderOfTheLicenceClasses() { // AC4
        assertThat(service.licenceCategories())
                .extracting(VehicleOptionResponse::value)
                .containsExactly("AM", "A1", "A2", "A", "B", "C", "D", "BOAT");
        assertThat(service.licenceCategories()).contains(new VehicleOptionResponse("BOAT", "Boat licence"));
    }

    private static VehicleType type(VehicleCategory category) {
        VehicleType type = new VehicleType();
        type.setType(category);
        return type;
    }
}
