package ua.tqs.joyride.simulator.fleet;

/**
 * A point on the map, in WGS84 degrees.
 *
 * @param lat latitude, -90 to 90
 * @param lon longitude, -180 to 180
 */
public record GeoPoint(double lat, double lon) {

    private static final double EARTH_RADIUS_METRES = 6_371_000;

    public GeoPoint {
        if (Double.isNaN(lat) || Math.abs(lat) > 90 || Double.isNaN(lon) || Math.abs(lon) > 180) {
            throw new IllegalArgumentException("Not a position: " + lat + ", " + lon);
        }
    }

    /** The distance along the Earth's surface (haversine), in metres. */
    public double metresTo(GeoPoint other) {
        double dLat = Math.toRadians(other.lat - lat);
        double dLon = Math.toRadians(other.lon - lon);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2) + Math.cos(Math.toRadians(lat))
                * Math.cos(Math.toRadians(other.lat)) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * EARTH_RADIUS_METRES * Math.asin(Math.min(1, Math.sqrt(a)));
    }

    /**
     * The point {@code metres} along the straight line to {@code target}; the target itself when it is that close or
     * closer. Over a town's distances the straight line between two coordinates is near enough.
     */
    public GeoPoint towards(GeoPoint target, double metres) {
        double distance = metresTo(target);
        if (distance <= metres || distance == 0) {
            return target;
        }
        double fraction = metres / distance;
        return new GeoPoint(lat + (target.lat - lat) * fraction, lon + (target.lon - lon) * fraction);
    }
}
