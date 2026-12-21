package br.dev.jobson.tv.push;

import java.net.URI;
import java.security.GeneralSecurityException;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sends notifications to the devices of the given users after the current transaction commits, on a separate thread,
 * so a slow push service never delays or breaks the request. Failures are logged and dropped (no retries).
 */
@Service
public class PushNotifier {

    /** What the service worker shows. {@code url}: hash route opened by a tap, always inside the app. */
    public record Message(String title, String body, String url, String tag) {}

    /** How long the push service keeps a message for a phone that is offline. */
    static final String TTL_SECONDS = "86400";

    private static final Logger log = LoggerFactory.getLogger(PushNotifier.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final VapidKeys keys;
    private final PushSubscriptionStore store;
    private final PushEndpoints endpoints;
    private final PushTransport transport;
    private final Executor executor = Executors.newVirtualThreadPerTaskExecutor();

    public PushNotifier(VapidKeys keys, PushSubscriptionStore store, PushEndpoints endpoints, PushTransport transport) {
        this.keys = keys;
        this.store = store;
        this.endpoints = endpoints;
        this.transport = transport;
    }

    public void notify(Collection<UUID> userIds, Message message) {
        if (!keys.enabled() || userIds.isEmpty()) {
            return;
        }
        List<UUID> recipients = List.copyOf(userIds);
        Runnable task = () -> executor.execute(() -> deliver(recipients, message));
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    task.run();
                }
            });
        } else {
            task.run();
        }
    }

    void deliver(List<UUID> recipients, Message message) {
        byte[] payload;
        try {
            payload = JSON.writeValueAsBytes(message);
        } catch (RuntimeException e) {
            log.warn("push: could not serialize the message", e);
            return;
        }
        for (PushSubscriptionStore.Subscription s : store.forUsers(recipients)) {
            send(s, payload);
        }
    }

    private void send(PushSubscriptionStore.Subscription s, byte[] payload) {
        // Checked again: the allowlist may have changed since the device subscribed.
        URI uri = endpoints.parse(s.endpoint()).orElse(null);
        if (uri == null) {
            store.deleteGone(s.endpoint());
            return;
        }
        int status;
        try {
            byte[] body = WebPushCrypto.encrypt(payload, s.p256dh(), s.auth());
            Map<String, String> headers = new LinkedHashMap<>();
            headers.put("Authorization", keys.authorization(uri));
            headers.put("Content-Encoding", "aes128gcm");
            headers.put("Content-Type", "application/octet-stream");
            headers.put("TTL", TTL_SECONDS);
            headers.put("Urgency", "normal");
            status = transport.send(uri, headers, body);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            log.warn("push: invalid subscription keys, removing it (host {})", uri.getHost());
            store.deleteGone(s.endpoint());
            return;
        }
        if (status == 404 || status == 410) {
            store.deleteGone(s.endpoint()); // the user turned notifications off or uninstalled the app
        } else if (status < 200 || status >= 300) {
            // The endpoint is a secret URL: only its host goes to the log.
            log.warn("push: delivery failed with status {} (host {})", status, uri.getHost());
        }
    }

    /** Shortens text for a notification body. */
    public static String shorten(String text, int max) {
        String clean = text == null ? "" : text.strip().replaceAll("\\s+", " ");
        return clean.length() <= max ? clean : clean.substring(0, max - 1).stripTrailing() + "…";
    }
}
