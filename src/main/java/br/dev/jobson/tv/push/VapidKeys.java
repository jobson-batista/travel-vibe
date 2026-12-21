package br.dev.jobson.tv.push;

import java.math.BigInteger;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.Signature;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECPrivateKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import org.springframework.stereotype.Component;

/**
 * The server's VAPID key pair (RFC 8292): push services only accept messages signed with the key the browser
 * subscribed with. The private key comes from TRAVEL_PUSH_PRIVATE_KEY and never leaves the server.
 */
@Component
public class VapidKeys {

    static final Duration TOKEN_LIFETIME = Duration.ofHours(12);
    private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();

    private final String publicKey;
    private final ECPrivateKey privateKey;
    private final String subject;
    private final Clock clock;

    public VapidKeys(PushProperties props, Clock clock) {
        this.clock = clock;
        this.subject = props.subject();
        if (props.publicKey() == null) {
            this.publicKey = null;
            this.privateKey = null;
            return;
        }
        try {
            ECPublicKey pub = WebPushCrypto.publicKey(WebPushCrypto.decode(props.publicKey()));
            byte[] d = WebPushCrypto.decode(props.privateKey());
            if (d.length != 32) {
                throw new GeneralSecurityException("private key must be 32 bytes");
            }
            ECPrivateKey priv = (ECPrivateKey) KeyFactory.getInstance("EC")
                    .generatePrivate(new ECPrivateKeySpec(new BigInteger(1, d), WebPushCrypto.P256));
            // The two variables must be one pair, or every push would be rejected without a clear reason.
            byte[] probe = "vapid".getBytes(StandardCharsets.US_ASCII);
            Signature s = Signature.getInstance("SHA256withECDSA");
            s.initSign(priv);
            s.update(probe);
            byte[] sig = s.sign();
            s.initVerify(pub);
            s.update(probe);
            if (!s.verify(sig)) {
                throw new GeneralSecurityException("keys are not a pair");
            }
            this.publicKey = B64.encodeToString(WebPushCrypto.encodePoint(pub.getW()));
            this.privateKey = priv;
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            // The message never includes the key itself.
            throw new IllegalStateException("Invalid TRAVEL_PUSH_PUBLIC_KEY / TRAVEL_PUSH_PRIVATE_KEY: " + e.getMessage());
        }
    }

    public boolean enabled() {
        return publicKey != null;
    }

    /** Public key for the browser's subscribe call (base64url), or null when push is off. */
    public String publicKey() {
        return publicKey;
    }

    /** Value of the Authorization header for a push to {@code endpoint}. */
    String authorization(URI endpoint) throws GeneralSecurityException {
        String audience = endpoint.getScheme() + "://" + endpoint.getRawAuthority();
        long exp = clock.instant().plus(TOKEN_LIFETIME).getEpochSecond();
        String header = b64("{\"typ\":\"JWT\",\"alg\":\"ES256\"}");
        String claims = b64("{\"aud\":\"" + json(audience) + "\",\"exp\":" + exp + ",\"sub\":\"" + json(subject) + "\"}");
        Signature s = Signature.getInstance("SHA256withECDSAinP1363Format");
        s.initSign(privateKey);
        s.update((header + "." + claims).getBytes(StandardCharsets.US_ASCII));
        String jwt = header + "." + claims + "." + B64.encodeToString(s.sign());
        return "vapid t=" + jwt + ", k=" + publicKey;
    }

    private static String b64(String s) {
        return B64.encodeToString(s.getBytes(StandardCharsets.UTF_8));
    }

    /** The audience and subject come from configuration and a parsed URI, but are escaped anyway. */
    private static String json(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
