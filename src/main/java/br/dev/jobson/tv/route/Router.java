package br.dev.jobson.tv.route;

import java.util.List;

/** Computes a driving route through points, in order. */
public interface Router {

    /** A point: latitude and longitude in degrees. */
    record Point(double latitude, double longitude) {}

    /**
     * The route: an encoded polyline (precision 5) and, for each leg between two consecutive points, its length
     * in metres and its duration in seconds.
     */
    record Route(String geometry, int[] legMeters, int[] legSeconds) {}

    boolean enabled();

    /**
     * @throws RouteException with a message safe to show when the service cannot route (no key, quota, a point far
     *         from any road, the service down)
     */
    Route route(List<Point> points);
}
