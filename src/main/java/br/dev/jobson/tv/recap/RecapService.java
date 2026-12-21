package br.dev.jobson.tv.recap;

import br.dev.jobson.tv.common.BusinessException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RecapService {

    static final int FIRST_YEAR = 2025;

    private final RecapStore store;
    private final Clock clock;

    public RecapService(RecapStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    /** The year the app offers: the current one, or the one just ended while it is still January. */
    public int defaultYear() {
        LocalDate today = LocalDate.now(clock.withZone(RecapCalculator.ZONE));
        return today.getMonthValue() == 1 ? today.getYear() - 1 : today.getYear();
    }

    @Transactional(readOnly = true)
    public RecapCalculator.Recap recap(UUID userId, Integer year) {
        int current = LocalDate.now(clock.withZone(RecapCalculator.ZONE)).getYear();
        int y = year == null ? defaultYear() : year;
        if (y < FIRST_YEAR || y > current) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Ano inválido.");
        }
        return RecapCalculator.calculate(y, store.places(userId, y), store.photosPerPlace(userId, y),
                store.companions(userId), store.unlocks(userId));
    }
}
