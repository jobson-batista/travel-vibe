package br.dev.jobson.tv.push;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class WebPushCryptoTest {

    private final PushTestKeys.Browser browser = PushTestKeys.browser();

    @Test
    void onlyTheSubscribedBrowserCanReadTheMessage() throws Exception {
        byte[] body = WebPushCrypto.encrypt("{\"title\":\"Olá\"}".getBytes(StandardCharsets.UTF_8),
                browser.p256dh(), browser.authB64());
        assertThat(browser.decrypt(body)).isEqualTo("{\"title\":\"Olá\"}");

        byte[] again = WebPushCrypto.encrypt("{\"title\":\"Olá\"}".getBytes(StandardCharsets.UTF_8),
                browser.p256dh(), browser.authB64());
        assertThat(again).isNotEqualTo(body); // new salt and key every time

        var other = new PushTestKeys.Browser(browser.pair(), new byte[16]);
        assertThatThrownBy(() -> other.decrypt(body)).isInstanceOf(GeneralSecurityException.class);
    }

    @Test
    void refusesBadKeysAndMessagesThatDoNotFit() {
        byte[] msg = {1};
        assertThatThrownBy(() -> WebPushCrypto.encrypt(msg, "AAAA", browser.authB64()))
                .isInstanceOf(GeneralSecurityException.class);
        assertThatThrownBy(() -> WebPushCrypto.encrypt(msg, browser.p256dh(), "AAAA"))
                .isInstanceOf(GeneralSecurityException.class);
        assertThatThrownBy(() -> WebPushCrypto.encrypt(new byte[WebPushCrypto.MAX_PLAINTEXT + 1], browser.p256dh(),
                browser.authB64())).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void checksThatThePointIsOnTheCurve() {
        assertThat(WebPushCrypto.isValidPublicKey(browser.p256dh())).isTrue();
        byte[] bad = WebPushCrypto.decode(browser.p256dh());
        bad[64] ^= 1;
        assertThat(WebPushCrypto.isValidPublicKey(Base64.getUrlEncoder().withoutPadding().encodeToString(bad))).isFalse();
        byte[] compressed = new byte[65];
        compressed[0] = 2;
        assertThat(WebPushCrypto.isValidPublicKey(Base64.getUrlEncoder().encodeToString(compressed))).isFalse();
        assertThat(WebPushCrypto.isValidPublicKey("not base64 !")).isFalse();
    }
}
