package br.dev.jobson.tv.route;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Driving routes, read from the TRAVEL_ORS_* variables. Without the API key the app runs without road routes (the
 * phone falls back to straight lines). The key is only ever used here, on the server.
 */
@ConfigurationProperties(prefix = "travel.routing")
public record RoutingProperties(String orsUrl, String orsApiKey, int dailyLimit) {

    public RoutingProperties {
        orsUrl = orsUrl == null || orsUrl.isBlank() ? "https://api.heigit.org/openrouteservice" : orsUrl.strip();
        orsApiKey = orsApiKey == null || orsApiKey.isBlank() ? null : orsApiKey.strip();
        dailyLimit = dailyLimit <= 0 ? 1800 : dailyLimit;
        if (!orsUrl.startsWith("https://")) {
            throw new IllegalArgumentException("travel.routing.ors-url must use https://");
        }
    }

    public boolean enabled() {
        return orsApiKey != null;
    }
}
