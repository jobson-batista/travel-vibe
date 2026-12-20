package br.dev.jobson.tv.support;

import br.dev.jobson.tv.common.BusinessException;
import br.dev.jobson.tv.common.RateLimiter;
import java.time.Clock;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** Saves Help screen messages. The text never goes to the log (it may hold personal data). */
@Service
public class SupportService {

    private static final Logger log = LoggerFactory.getLogger(SupportService.class);
    static final int MIN_LENGTH = 10;
    static final int MAX_LENGTH = 2000;
    /** Messages per user within the rate limiter's window (travel.login-lockout, 15 minutes by default). */
    static final int MAX_MESSAGES = 5;
    /** Control characters other than tab and line breaks. */
    private static final Pattern CONTROL = Pattern.compile("[\\p{Cc}&&[^\\t\\n\\r]]");
    /** Build versions look like "c024c62-20-12-2026"; anything else is dropped, not stored. */
    private static final Pattern VERSION = Pattern.compile("[A-Za-z0-9._+-]{1,40}");

    private final SupportMessageRepository messages;
    private final RateLimiter rateLimiter;
    private final Clock clock;

    public SupportService(SupportMessageRepository messages, RateLimiter rateLimiter, Clock clock) {
        this.messages = messages;
        this.rateLimiter = rateLimiter;
        this.clock = clock;
    }

    public SupportMessage send(UUID userId, SupportCategory category, String text, String appVersion) {
        if (category == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Escolha o tipo da mensagem.");
        }
        String message = text == null ? "" : CONTROL.matcher(text).replaceAll("").strip();
        if (message.length() < MIN_LENGTH) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "Escreva pelo menos " + MIN_LENGTH + " caracteres na mensagem.");
        }
        if (message.length() > MAX_LENGTH) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "A mensagem pode ter até " + MAX_LENGTH + " caracteres.");
        }
        String key = "support:" + userId;
        if (rateLimiter.isBlocked(key)) {
            throw new BusinessException(HttpStatus.TOO_MANY_REQUESTS,
                    "Você enviou muitas mensagens seguidas. Tente de novo em alguns minutos.");
        }
        rateLimiter.record(key, MAX_MESSAGES);
        String version = appVersion != null && VERSION.matcher(appVersion).matches() ? appVersion : null;
        SupportMessage saved = messages.save(new SupportMessage(userId, category, message, version, clock.instant()));
        log.info("Support message saved: id={} userId={} category={}", saved.getId(), userId, category);
        return saved;
    }
}
