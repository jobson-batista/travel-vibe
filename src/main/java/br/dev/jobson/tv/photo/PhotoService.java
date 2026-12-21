package br.dev.jobson.tv.photo;

import br.dev.jobson.tv.achievement.AchievementService;
import br.dev.jobson.tv.common.BusinessException;
import br.dev.jobson.tv.common.NotFoundException;
import br.dev.jobson.tv.friendship.FriendshipService;
import br.dev.jobson.tv.place.Place;
import br.dev.jobson.tv.place.PlaceRepository;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class PhotoService {

    public static final int MAX_PHOTOS_PER_PLACE = 5;
    public static final int MAX_BYTES = 5 * 1024 * 1024;

    private static final Logger log = LoggerFactory.getLogger(PhotoService.class);

    public record StoredFile(InputStream content, String contentType, long sizeBytes) {}

    private final PhotoRepository photos;
    private final PlaceRepository places;
    private final FriendshipService friendships;
    private final PhotoStorage storage;
    private final AchievementService achievements;
    private final Clock clock;

    public PhotoService(PhotoRepository photos, PlaceRepository places, FriendshipService friendships,
                        PhotoStorage storage, AchievementService achievements, Clock clock) {
        this.photos = photos;
        this.places = places;
        this.friendships = friendships;
        this.storage = storage;
        this.achievements = achievements;
        this.clock = clock;
    }

    /** Stores the photo (idempotent PUT with an id generated on the phone). Only the place owner can upload. */
    @Transactional
    public boolean save(UUID me, UUID placeId, UUID photoId, byte[] data) {
        Place place = places.findById(placeId).orElseThrow(NotFoundException::new);
        if (!place.getUserId().equals(me)) {
            throw new NotFoundException();
        }
        var existing = photos.findById(photoId);
        if (existing.isPresent()) {
            if (!existing.get().getPlaceId().equals(placeId)) {
                throw new NotFoundException();
            }
            return false;
        }
        if (data.length == 0 || data.length > MAX_BYTES) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "A foto deve ter no máximo 5 MB.");
        }
        String type = ImageType.detect(data).orElseThrow(() ->
                new BusinessException(HttpStatus.BAD_REQUEST, "Formato de foto não aceito. Use JPEG, PNG ou WebP."));
        if (photos.countByPlaceId(placeId) >= MAX_PHOTOS_PER_PLACE) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Cada lugar pode ter até 5 fotos.");
        }
        try {
            storage.save(photoId, data);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to write the photo", e);
        }
        // If the transaction fails, the written file is deleted.
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) {
                    storage.delete(photoId);
                }
            }
        });
        photos.saveAndFlush(new Photo(photoId, placeId, type, data.length, clock.instant()));
        log.info("Photo saved: photoId={} placeId={} userId={}", photoId, placeId, me);
        achievements.evaluate(me); // photos count for "Fotógrafo"
        return true;
    }

    /** Opens the photo if the requester is the place owner or a friend of theirs. */
    @Transactional(readOnly = true)
    public StoredFile open(UUID me, UUID photoId) {
        Photo f = photos.findById(photoId).orElseThrow(NotFoundException::new);
        Place p = places.findById(f.getPlaceId()).orElseThrow(NotFoundException::new);
        if (!friendships.canView(me, p.getUserId())) {
            throw new NotFoundException();
        }
        try {
            return new StoredFile(storage.open(photoId), f.getContentType(), f.getSizeBytes());
        } catch (IOException e) {
            log.error("Photo file missing: photoId={}", photoId, e);
            throw new NotFoundException();
        }
    }

    /** Deletes the photo. Idempotent. */
    @Transactional
    public void delete(UUID me, UUID photoId) {
        photos.findById(photoId).ifPresent(f -> {
            Place p = places.findById(f.getPlaceId()).orElseThrow(NotFoundException::new);
            if (!p.getUserId().equals(me)) {
                throw new NotFoundException();
            }
            photos.delete(f);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    storage.delete(photoId);
                }
            });
        });
    }
}
