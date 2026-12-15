package ua.tqs.joyride.bdd;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Clock;

import io.cucumber.java.Before;
import io.cucumber.java.ParameterType;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.service.telemetry.TelemetryPort;
import ua.tqs.joyride.service.telemetry.VehicleCommand;
import ua.tqs.joyride.service.telemetry.VehicleReading;
import ua.tqs.joyride.support.RecordingVehicleCommands;
import ua.tqs.joyride.support.RecordingVehicleCommands.Sent;

/**
 * Steps of vehicle_commands.feature (SCRUM-429). The commands that would go to the fleet simulator are recorded by
 * {@link RecordingVehicleCommands}; the vehicle's readings are handed to the {@link TelemetryPort}, as the MQTT adapter
 * does. The trips come from the steps of {@link TripChangeSteps} and {@link TripTimesSteps}.
 */
public class VehicleCommandSteps {

    private final TripChangeSteps tripSteps;
    private final RecordingVehicleCommands commands;
    private final TelemetryPort telemetry;
    private final VehicleRepository vehicles;
    private final Clock clock;

    public VehicleCommandSteps(TripChangeSteps tripSteps, RecordingVehicleCommands commands, TelemetryPort telemetry,
            VehicleRepository vehicles, Clock clock) {
        this.tripSteps = tripSteps;
        this.commands = commands;
        this.telemetry = telemetry;
        this.vehicles = vehicles;
        this.clock = clock;
    }

    @Before
    public void forgetTheCommands() {
        commands.reset();
    }

    /** Where a vehicle reports itself: waiting at a hub, or riding between two. */
    @ParameterType("at a hub|between hubs")
    public boolean whereItIs(String where) {
        return "at a hub".equals(where);
    }

    @When("the vehicle of the trip {string} reports that it is unlocked {whereItIs}")
    public void theVehicleReportsThatItIsUnlocked(String title, boolean atHub) {
        telemetry.record(new VehicleReading(vehicleCode(title), clock.instant(), new BigDecimal("55"), false,
                new BigDecimal("40.6437"), new BigDecimal("-8.6408"), null, atHub));
    }

    @Then("the vehicle of the trip {string} is sent the command {word}")
    public void theVehicleIsSentTheCommand(String title, String command) {
        assertThat(commands.sent()).containsExactly(new Sent(vehicleCode(title), VehicleCommand.valueOf(command)));
    }

    @Then("no command is sent to the vehicle of the trip {string}")
    public void noCommandIsSent(String title) {
        assertThat(commands.sent()).as("commands sent to %s", vehicleCode(title)).isEmpty();
    }

    private String vehicleCode(String title) {
        return vehicles.findById(tripSteps.trip(title).getVehicle().getId()).orElseThrow().getCode();
    }
}
