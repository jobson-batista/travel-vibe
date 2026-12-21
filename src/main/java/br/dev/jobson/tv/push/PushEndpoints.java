package br.dev.jobson.tv.push;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Accepts only endpoints of known push services (allowlist of host suffixes, HTTPS, default port, no user info), so a
 * client cannot make the server send requests to internal addresses (SSRF).
 */
@Component
public class PushEndpoints {

    private final List<String> allowedHosts;

    public PushEndpoints(PushProperties props) {
        this.allowedHosts = props.allowedHosts().stream().map(h -> h.strip().toLowerCase(Locale.ROOT))
                .filter(h -> !h.isEmpty()).toList();
    }

    public Optional<URI> parse(String endpoint) {
        if (endpoint == null || endpoint.length() > 1000) {
            return Optional.empty();
        }
        try {
            URI uri = new URI(endpoint);
            String host = uri.getHost();
            if (!"https".equals(uri.getScheme()) || host == null || uri.getRawUserInfo() != null
                    || uri.getPort() != -1 || uri.getRawFragment() != null) {
                return Optional.empty();
            }
            String h = host.toLowerCase(Locale.ROOT);
            boolean allowed = allowedHosts.stream().anyMatch(a -> h.equals(a) || h.endsWith("." + a));
            return allowed ? Optional.of(uri) : Optional.empty();
        } catch (URISyntaxException e) {
            return Optional.empty();
        }
    }
}
