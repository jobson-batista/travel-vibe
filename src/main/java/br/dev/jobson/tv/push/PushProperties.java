package br.dev.jobson.tv.push;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Web Push settings, read from the TRAVEL_PUSH_* variables. Without both VAPID keys the app runs with push turned
 * off. {@code allowedHosts}: suffixes of the push services the server may send to (protection against SSRF).
 */
@ConfigurationProperties(prefix = "travel.push")
public record PushProperties(String publicKey, String privateKey, String subject, List<String> allowedHosts) {

    public PushProperties {
        publicKey = blankToNull(publicKey);
        privateKey = blankToNull(privateKey);
        subject = subject == null || subject.isBlank() ? "mailto:admin@localhost" : subject.strip();
        allowedHosts = allowedHosts == null ? List.of() : List.copyOf(allowedHosts);
        if ((publicKey == null) != (privateKey == null)) {
            throw new IllegalArgumentException("travel.push.public-key and travel.push.private-key go together");
        }
        if (!subject.startsWith("mailto:") && !subject.startsWith("https://")) {
            throw new IllegalArgumentException("travel.push.subject must start with mailto: or https://");
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
