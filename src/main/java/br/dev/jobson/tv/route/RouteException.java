package br.dev.jobson.tv.route;

/** The route could not be computed. {@code reason} says why, so the caller picks the message and status. */
public class RouteException extends RuntimeException {

    public enum Reason { DISABLED, QUOTA, UNROUTABLE, UNAVAILABLE }

    private final Reason reason;

    public RouteException(Reason reason) {
        super(reason.name());
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
