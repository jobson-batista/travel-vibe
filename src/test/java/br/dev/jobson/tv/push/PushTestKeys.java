package br.dev.jobson.tv.push;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** Key pairs for tests and the browser side of RFC 8291 (decryption), to check what the server sends. */
public final class PushTestKeys {

    private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();

    /** A VAPID pair as the TRAVEL_PUSH_* variables hold it. */
    public record Vapid(String publicKey, String privateKey) {}

    /** A browser subscription: its key pair and auth secret. */
    public record Browser(KeyPair pair, byte[] auth) {
        public String p256dh() {
            return B64.encodeToString(WebPushCrypto.encodePoint(((ECPublicKey) pair.getPublic()).getW()));
        }

        public String authB64() {
            return B64.encodeToString(auth);
        }

        /** Decrypts a body the server sent to this browser. */
        public String decrypt(byte[] body) throws Exception {
            ByteBuffer b = ByteBuffer.wrap(body);
            byte[] salt = new byte[16];
            b.get(salt);
            int rs = b.getInt();
            if (rs != WebPushCrypto.RECORD_SIZE) {
                throw new IllegalStateException("record size " + rs);
            }
            byte[] asPublic = new byte[b.get()];
            b.get(asPublic);
            byte[] ciphertext = new byte[b.remaining()];
            b.get(ciphertext);

            KeyAgreement agreement = KeyAgreement.getInstance("ECDH");
            agreement.init(pair.getPrivate());
            agreement.doPhase(WebPushCrypto.publicKey(asPublic), true);
            byte[] uaPublic = WebPushCrypto.decode(p256dh());
            byte[] prkKey = WebPushCrypto.hmac(auth, agreement.generateSecret());
            byte[] ikm = WebPushCrypto.hmac(prkKey, WebPushCrypto.concat(
                    "WebPush: info\0".getBytes(StandardCharsets.US_ASCII), uaPublic, asPublic, new byte[] {1}));
            byte[] prk = WebPushCrypto.hmac(salt, ikm);
            byte[] cek = Arrays.copyOf(WebPushCrypto.hmac(prk,
                    "Content-Encoding: aes128gcm\0\1".getBytes(StandardCharsets.US_ASCII)), 16);
            byte[] nonce = Arrays.copyOf(WebPushCrypto.hmac(prk,
                    "Content-Encoding: nonce\0\1".getBytes(StandardCharsets.US_ASCII)), 12);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(cek, "AES"), new GCMParameterSpec(128, nonce));
            byte[] plain = cipher.doFinal(ciphertext);
            if (plain[plain.length - 1] != 2) {
                throw new IllegalStateException("missing last-record delimiter");
            }
            return new String(plain, 0, plain.length - 1, StandardCharsets.UTF_8);
        }
    }

    private PushTestKeys() {}

    public static Vapid vapid() {
        KeyPair pair = pair();
        byte[] d = ((ECPrivateKey) pair.getPrivate()).getS().toByteArray();
        byte[] raw = new byte[32];
        int len = Math.min(d.length, 32);
        System.arraycopy(d, d.length - len, raw, 32 - len, len);
        return new Vapid(B64.encodeToString(WebPushCrypto.encodePoint(((ECPublicKey) pair.getPublic()).getW())),
                B64.encodeToString(raw));
    }

    public static Browser browser() {
        byte[] auth = new byte[16];
        new java.security.SecureRandom().nextBytes(auth);
        return new Browser(pair(), auth);
    }

    static KeyPair pair() {
        try {
            KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
            g.initialize(WebPushCrypto.P256);
            return g.generateKeyPair();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
