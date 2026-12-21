package br.dev.jobson.tv.push;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class PushEndpointsTest {

    private final PushEndpoints endpoints = new PushEndpoints(new PushProperties(null, null, null,
            List.of(" fcm.googleapis.com", "push.apple.com", "")));

    @Test
    void acceptsOnlyKnownPushServicesOverHttps() {
        assertThat(endpoints.parse("https://fcm.googleapis.com/fcm/send/abc:def")).isPresent();
        assertThat(endpoints.parse("https://web.push.apple.com/QWx1bm8")).isPresent();
        assertThat(endpoints.parse("https://WEB.PUSH.APPLE.COM/x")).isPresent();

        assertThat(endpoints.parse("http://fcm.googleapis.com/fcm/send/abc")).isEmpty();
        assertThat(endpoints.parse("https://evilpush.apple.com.attacker.net/x")).isEmpty();
        assertThat(endpoints.parse("https://notpush.apple.com/x")).isEmpty();
        assertThat(endpoints.parse("https://localhost/x")).isEmpty();
        assertThat(endpoints.parse("https://169.254.169.254/latest")).isEmpty();
        assertThat(endpoints.parse("https://fcm.googleapis.com:8443/x")).isEmpty();
        assertThat(endpoints.parse("https://user@fcm.googleapis.com/x")).isEmpty();
        assertThat(endpoints.parse("https://fcm.googleapis.com/x#frag")).isEmpty();
        assertThat(endpoints.parse("https://fcm.googleapis.com/x y")).isEmpty();
        assertThat(endpoints.parse("https://fcm.googleapis.com/" + "a".repeat(1000))).isEmpty();
        assertThat(endpoints.parse(null)).isEmpty();
        assertThat(endpoints.parse("mailto:x@y.z")).isEmpty();
    }
}
