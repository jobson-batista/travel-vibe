package br.dev.jobson.tv.recap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.dev.jobson.tv.common.BusinessException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RecapServiceTest {

    private final RecapStore store = mock(RecapStore.class);
    private final UUID me = UUID.randomUUID();

    private RecapService at(String instant) {
        when(store.places(any(), anyInt())).thenReturn(List.of());
        when(store.photosPerPlace(any(), anyInt())).thenReturn(Map.of());
        return new RecapService(store, Clock.fixed(Instant.parse(instant), ZoneOffset.UTC));
    }

    @Test
    void offersTheCurrentYearAndTheOneJustEndedDuringJanuary() {
        assertThat(at("2026-12-21T12:00:00Z").defaultYear()).isEqualTo(2026);
        // 1 Jan 2027 01:00 UTC is still 31 Dec 2026 in Fortaleza.
        assertThat(at("2027-01-01T01:00:00Z").defaultYear()).isEqualTo(2026);
        assertThat(at("2027-01-20T12:00:00Z").defaultYear()).isEqualTo(2026);
        assertThat(at("2027-02-01T12:00:00Z").defaultYear()).isEqualTo(2027);
    }

    @Test
    void readsTheRequestedYearAndRejectsOthers() {
        var service = at("2026-12-21T12:00:00Z");
        assertThat(service.recap(me, null).year()).isEqualTo(2026);
        assertThat(service.recap(me, 2025).year()).isEqualTo(2025);
        verify(store).places(me, 2025);
        assertThatThrownBy(() -> service.recap(me, 2024)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.recap(me, 2027)).isInstanceOf(BusinessException.class);
    }
}
