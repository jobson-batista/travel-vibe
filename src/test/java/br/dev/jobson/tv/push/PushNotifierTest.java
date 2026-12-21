package br.dev.jobson.tv.push;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.net.URI;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;

class PushNotifierTest {

    private static final String APPLE = "https://web.push.apple.com/QWx1bm8";
    private static final String GOOGLE = "https://fcm.googleapis.com/fcm/send/x";

    private final PushTestKeys.Vapid vapid = PushTestKeys.vapid();
    private final PushTestKeys.Browser browser = PushTestKeys.browser();
    private final PushProperties props = new PushProperties(vapid.publicKey(), vapid.privateKey(), null,
            List.of("push.apple.com", "fcm.googleapis.com"));
    private final PushSubscriptionStore store = mock(PushSubscriptionStore.class);
    private final PushTransport transport = mock(PushTransport.class);
    private final PushNotifier notifier = new PushNotifier(new VapidKeys(props, Clock.systemUTC()), store,
            new PushEndpoints(props), transport);
    private final UUID ana = UUID.randomUUID();
    private final PushNotifier.Message message = new PushNotifier.Message("Ana registrou um lugar", "Cantina",
            "/place/1", "place-1");

    @AfterEach
    void clearSync() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private PushSubscriptionStore.Subscription sub(String endpoint) {
        return new PushSubscriptionStore.Subscription(ana, endpoint, browser.p256dh(), browser.authB64());
    }

    @Test
    @SuppressWarnings("unchecked")
    void sendsAnEncryptedSignedMessage() throws Exception {
        when(store.forUsers(List.of(ana))).thenReturn(List.of(sub(APPLE)));
        when(transport.send(any(), any(), any())).thenReturn(201);
        notifier.deliver(List.of(ana), message);

        ArgumentCaptor<Map<String, String>> headers = ArgumentCaptor.forClass(Map.class);
        ArgumentCaptor<byte[]> body = ArgumentCaptor.forClass(byte[].class);
        verify(transport).send(eq(URI.create(APPLE)), headers.capture(), body.capture());
        assertThat(headers.getValue()).containsEntry("Content-Encoding", "aes128gcm").containsEntry("TTL", "86400")
                .containsKey("Authorization");
        var json = JsonMapper.builder().build().readTree(browser.decrypt(body.getValue()));
        assertThat(json.get("title").asString()).isEqualTo("Ana registrou um lugar");
        assertThat(json.get("body").asString()).isEqualTo("Cantina");
        assertThat(json.get("url").asString()).isEqualTo("/place/1");
        assertThat(json.get("tag").asString()).isEqualTo("place-1");
        verify(store, never()).deleteGone(anyString());
    }

    @Test
    void forgetsDevicesThatAreGoneOrNotAllowedAndKeepsTheRestOnErrors() {
        var gone = sub(GOOGLE);
        var failing = sub(APPLE + "2");
        var notAllowed = sub("https://localhost/x");
        var badKeys = new PushSubscriptionStore.Subscription(ana, APPLE + "3", "AAAA", browser.authB64());
        when(store.forUsers(List.of(ana))).thenReturn(List.of(gone, failing, notAllowed, badKeys));
        when(transport.send(eq(URI.create(GOOGLE)), any(), any())).thenReturn(410);
        when(transport.send(eq(URI.create(APPLE + "2")), any(), any())).thenReturn(-1);
        notifier.deliver(List.of(ana), message);

        verify(store).deleteGone(GOOGLE);
        verify(store).deleteGone("https://localhost/x");
        verify(store).deleteGone(APPLE + "3");
        verify(store, never()).deleteGone(APPLE + "2");
    }

    @Test
    void sendsOnlyAfterTheTransactionCommits() {
        when(store.forUsers(List.of(ana))).thenReturn(List.of(sub(APPLE)));
        when(transport.send(any(), any(), any())).thenReturn(201);
        TransactionSynchronizationManager.initSynchronization();
        notifier.notify(List.of(ana), message);
        verify(store, never()).forUsers(any());
        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        verify(transport, timeout(5000)).send(eq(URI.create(APPLE)), any(), any());
    }

    @Test
    void doesNothingWhenOffOrWithoutRecipients() {
        var off = new PushNotifier(new VapidKeys(new PushProperties(null, null, null, null), Clock.systemUTC()), store,
                new PushEndpoints(props), transport);
        off.notify(List.of(ana), message);
        notifier.notify(List.of(), message);
        notifier.notify(List.of(ana), message); // outside a transaction: sent right away
        verify(store, timeout(5000)).forUsers(List.of(ana));
        verify(store, timeout(5000).times(1)).forUsers(any());
    }

    @Test
    void shortensLongText() {
        assertThat(PushNotifier.shorten("  Muito   bom\n lugar ", 140)).isEqualTo("Muito bom lugar");
        assertThat(PushNotifier.shorten("abcdef", 4)).isEqualTo("abc…");
        assertThat(PushNotifier.shorten(null, 4)).isEmpty();
    }
}
