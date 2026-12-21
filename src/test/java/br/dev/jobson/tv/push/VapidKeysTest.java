package br.dev.jobson.tv.push;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.Signature;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.Test;

class VapidKeysTest {

    private static final Instant NOW = Instant.parse("2026-12-21T12:00:00Z");
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    private static PushProperties props(String pub, String priv) {
        return new PushProperties(pub, priv, "https://tv.example.com", List.of("push.apple.com"));
    }

    @Test
    void withoutKeysPushIsOff() {
        var keys = new VapidKeys(props(" ", null), clock);
        assertThat(keys.enabled()).isFalse();
        assertThat(keys.publicKey()).isNull();
    }

    @Test
    void signsATokenForThePushServiceOrigin() throws Exception {
        var pair = PushTestKeys.vapid();
        var keys = new VapidKeys(props(pair.publicKey(), pair.privateKey()), clock);
        assertThat(keys.enabled()).isTrue();
        assertThat(keys.publicKey()).isEqualTo(pair.publicKey());

        String header = keys.authorization(URI.create("https://web.push.apple.com/QWx1bm8?x=1"));
        assertThat(header).startsWith("vapid t=").endsWith(", k=" + pair.publicKey());
        String jwt = header.substring("vapid t=".length(), header.indexOf(','));
        String[] parts = jwt.split("\\.");
        String claims = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
        assertThat(claims).isEqualTo("{\"aud\":\"https://web.push.apple.com\",\"exp\":"
                + NOW.plus(VapidKeys.TOKEN_LIFETIME).getEpochSecond() + ",\"sub\":\"https://tv.example.com\"}");

        Signature s = Signature.getInstance("SHA256withECDSAinP1363Format");
        s.initVerify(WebPushCrypto.publicKey(WebPushCrypto.decode(pair.publicKey())));
        s.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
        assertThat(s.verify(Base64.getUrlDecoder().decode(parts[2]))).isTrue();
    }

    @Test
    void refusesKeysThatAreNotAPairOrMalformed() {
        var a = PushTestKeys.vapid();
        var b = PushTestKeys.vapid();
        assertThatThrownBy(() -> new VapidKeys(props(a.publicKey(), b.privateKey()), clock))
                .isInstanceOf(IllegalStateException.class).hasMessageNotContaining(b.privateKey());
        assertThatThrownBy(() -> new VapidKeys(props(a.publicKey(), "AAAA"), clock))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new VapidKeys(props("AAAA", a.privateKey()), clock))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void propertiesNeedBothKeysAndAValidSubject() {
        assertThatThrownBy(() -> new PushProperties("x", null, null, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PushProperties(null, null, "admin@x.com", null))
                .isInstanceOf(IllegalArgumentException.class);
        var p = new PushProperties(null, "", null, null);
        assertThat(p.subject()).startsWith("mailto:");
        assertThat(p.allowedHosts()).isEmpty();
    }
}
