package br.dev.jobson.tv.photo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.dev.jobson.tv.common.BusinessException;
import br.dev.jobson.tv.common.NotFoundException;
import br.dev.jobson.tv.friendship.FriendshipService;
import br.dev.jobson.tv.place.Place;
import br.dev.jobson.tv.place.PlaceRepository;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class PhotoServiceTest {

    private final br.dev.jobson.tv.achievement.AchievementService achievements =
            org.mockito.Mockito.mock(br.dev.jobson.tv.achievement.AchievementService.class);

    static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x00};
    private static final Instant NOW = Instant.parse("2026-12-20T12:00:00Z");

    private final PhotoRepository photos = mock(PhotoRepository.class);
    private final PlaceRepository places = mock(PlaceRepository.class);
    private final FriendshipService friendships = mock(FriendshipService.class);
    private final PhotoStorage storage = mock(PhotoStorage.class);
    private final PhotoService service = new PhotoService(photos, places, friendships, storage, achievements, Clock.fixed(NOW, ZoneOffset.UTC));

    private final UUID ana = UUID.randomUUID();
    private final Place place = new Place(UUID.randomUUID(), ana, NOW);

    @BeforeEach
    void setUp() {
        when(places.findById(place.getId())).thenReturn(Optional.of(place));
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach
    void tearDown() {
        TransactionSynchronizationManager.clearSynchronization();
    }

    private static void finish(int status) {
        TransactionSynchronizationManager.getSynchronizations().forEach(s -> {
            s.afterCompletion(status);
            if (status == TransactionSynchronization.STATUS_COMMITTED) {
                s.afterCommit();
            }
        });
    }

    @Test
    void storesTheOwnersPhotoAndKeepsTheFileWhenTheTransactionCommits() throws IOException {
        UUID id = UUID.randomUUID();
        assertThat(service.save(ana, place.getId(), id, JPEG)).isTrue();
        verify(storage).save(id, JPEG);
        verify(photos).saveAndFlush(any());
        finish(TransactionSynchronization.STATUS_COMMITTED);
        verify(storage, never()).delete(any());
    }

    @Test
    void deletesTheWrittenFileWhenTheTransactionFails() {
        UUID id = UUID.randomUUID();
        service.save(ana, place.getId(), id, JPEG);
        finish(TransactionSynchronization.STATUS_ROLLED_BACK);
        verify(storage).delete(id);
    }

    @Test
    void sendingTheSamePhotoAgainChangesNothing() {
        Photo existing = new Photo(UUID.randomUUID(), place.getId(), "image/jpeg", 4, NOW);
        when(photos.findById(existing.getId())).thenReturn(Optional.of(existing));
        assertThat(service.save(ana, place.getId(), existing.getId(), JPEG)).isFalse();

        Photo elsewhere = new Photo(UUID.randomUUID(), UUID.randomUUID(), "image/jpeg", 4, NOW);
        when(photos.findById(elsewhere.getId())).thenReturn(Optional.of(elsewhere));
        assertThatThrownBy(() -> service.save(ana, place.getId(), elsewhere.getId(), JPEG))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void refusesEmptyHugeFakeAndExtraPhotos() {
        assertThatThrownBy(() -> service.save(ana, place.getId(), UUID.randomUUID(), new byte[0]))
                .hasMessage("A foto deve ter no máximo 5 MB.");
        assertThatThrownBy(() -> service.save(ana, place.getId(), UUID.randomUUID(), new byte[PhotoService.MAX_BYTES + 1]))
                .hasMessage("A foto deve ter no máximo 5 MB.");
        assertThatThrownBy(() -> service.save(ana, place.getId(), UUID.randomUUID(), "<svg/>".getBytes()))
                .isInstanceOf(BusinessException.class).hasMessage("Formato de foto não aceito. Use JPEG, PNG ou WebP.");
        when(photos.countByPlaceId(place.getId())).thenReturn((long) PhotoService.MAX_PHOTOS_PER_PLACE);
        assertThatThrownBy(() -> service.save(ana, place.getId(), UUID.randomUUID(), JPEG))
                .hasMessage("Cada lugar pode ter até 5 fotos.");
    }

    @Test
    void onlyTheOwnerUploads() {
        assertThatThrownBy(() -> service.save(UUID.randomUUID(), place.getId(), UUID.randomUUID(), JPEG))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.save(ana, UUID.randomUUID(), UUID.randomUUID(), JPEG))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void aDiskFailureIsAnInternalError() throws IOException {
        doThrow(new IOException("disk full")).when(storage).save(any(), any());
        assertThatThrownBy(() -> service.save(ana, place.getId(), UUID.randomUUID(), JPEG))
                .isInstanceOf(UncheckedIOException.class);
    }

    @Test
    void opensForTheOwnerAndFriendsAndHidesAMissingFile() throws IOException {
        Photo f = new Photo(UUID.randomUUID(), place.getId(), "image/png", 4, NOW);
        when(photos.findById(f.getId())).thenReturn(Optional.of(f));
        UUID friend = UUID.randomUUID();
        when(friendships.canView(friend, ana)).thenReturn(true);
        when(storage.open(f.getId())).thenReturn(new ByteArrayInputStream(JPEG));

        var file = service.open(friend, f.getId());
        assertThat(file.contentType()).isEqualTo("image/png");
        assertThat(file.sizeBytes()).isEqualTo(4);

        assertThatThrownBy(() -> service.open(UUID.randomUUID(), f.getId())).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.open(friend, UUID.randomUUID())).isInstanceOf(NotFoundException.class);

        when(storage.open(f.getId())).thenThrow(new IOException("missing"));
        assertThatThrownBy(() -> service.open(friend, f.getId())).isInstanceOf(NotFoundException.class);
    }

    @Test
    void deletesTheFileOnlyAfterCommitAndOnlyForTheOwner() {
        Photo f = new Photo(UUID.randomUUID(), place.getId(), "image/png", 4, NOW);
        when(photos.findById(f.getId())).thenReturn(Optional.of(f));
        assertThatThrownBy(() -> service.delete(UUID.randomUUID(), f.getId())).isInstanceOf(NotFoundException.class);

        service.delete(ana, f.getId());
        verify(photos).delete(f);
        verify(storage, never()).delete(any());
        finish(TransactionSynchronization.STATUS_COMMITTED);
        verify(storage).delete(f.getId());

        service.delete(ana, UUID.randomUUID()); // already gone
    }
}
