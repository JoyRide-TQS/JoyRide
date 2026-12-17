package ua.tqs.joyride.simulator.fleet;

/**
 * The JoyRide hub a vehicle is kept at: where it parks, and where it goes back after its trip's route.
 *
 * @param id the hub's id, reported in the telemetry while the vehicle is there
 * @param position where it is
 */
public record Hub(String id, GeoPoint position) {
}
