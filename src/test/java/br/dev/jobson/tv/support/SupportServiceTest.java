package br.dev.jobson.tv.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.dev.jobson.tv.common.BusinessException;
import br.dev.jobson.tv.common.RateLimiter;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class SupportServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-20T12:00:00Z");

    private final SupportMessageRepository messages = mock(SupportMessageRepository.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final SupportService service =
            new SupportService(messages, new RateLimiter(Duration.ofMinutes(15), clock), clock);
    private final UUID user = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        when(messages.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    @Test
    void savesTheTrimmedTextWithoutControlCharacters() {
        SupportMessage m = service.send(user, SupportCategory.PROBLEM, "  O mapa\u0000 não abre\nno celular  ",
                "c024c62-20-12-2026");
        assertThat(m.getMessage()).isEqualTo("O mapa não abre\nno celular");
        assertThat(m.getUserId()).isEqualTo(user);
        assertThat(m.getCategory()).isEqualTo(SupportCategory.PROBLEM);
        assertThat(m.getAppVersion()).isEqualTo("c024c62-20-12-2026");
        assertThat(m.getCreatedAt()).isEqualTo(NOW);
        assertThat(m.getId()).isNotNull();
    }

    @Test
    void dropsAVersionThatDoesNotLookLikeOne() {
        assertThat(service.send(user, SupportCategory.QUESTION, "Como convido um amigo?", "<script>")
                .getAppVersion()).isNull();
        assertThat(service.send(user, SupportCategory.QUESTION, "Como convido um amigo?", null)
                .getAppVersion()).isNull();
    }

    @Test
    void rejectsAMissingCategoryAndTextsTooShortOrTooLong() {
        assertBadRequest(() -> service.send(user, null, "Uma mensagem qualquer", null), "Escolha o tipo");
        assertBadRequest(() -> service.send(user, SupportCategory.SUGGESTION, null, null), "pelo menos 10");
        assertBadRequest(() -> service.send(user, SupportCategory.SUGGESTION, "  curta \u0007  ", null),
                "pelo menos 10");
        assertBadRequest(() -> service.send(user, SupportCategory.SUGGESTION, "a".repeat(2001), null), "até 2000");
        assertThat(service.send(user, SupportCategory.SUGGESTION, "a".repeat(2000), null).getMessage()).hasSize(2000);
    }

    @Test
    void blocksTheSixthMessageInTheWindow() {
        for (int i = 0; i < 5; i++) {
            service.send(user, SupportCategory.QUESTION, "Pergunta número " + i, null);
        }
        assertThatThrownBy(() -> service.send(user, SupportCategory.QUESTION, "Mais uma pergunta", null))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.status()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS));
        // Another user is not affected.
        service.send(UUID.randomUUID(), SupportCategory.QUESTION, "Pergunta de outra pessoa", null);
    }

    @Test
    void aRejectedTextDoesNotCountAgainstTheLimit() {
        for (int i = 0; i < 10; i++) {
            assertThatThrownBy(() -> service.send(user, SupportCategory.QUESTION, "curta", null))
                    .isInstanceOf(BusinessException.class);
        }
        verify(messages, never()).save(any());
        service.send(user, SupportCategory.QUESTION, "Agora uma mensagem válida", null);
    }

    private static void assertBadRequest(Runnable call, String text) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(BusinessException.class, e -> {
            assertThat(e.status()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(e.getMessage()).contains(text);
        });
    }
}
