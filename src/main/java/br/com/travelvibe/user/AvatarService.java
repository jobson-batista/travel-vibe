package br.com.travelvibe.user;

import br.com.travelvibe.common.BusinessException;
import br.com.travelvibe.common.NotFoundException;
import br.com.travelvibe.photo.ImageType;
import br.com.travelvibe.photo.PhotoStorage;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Profile photo. Each upload gets a new random id, so the old URL stops working and the new one can be cached for good.
 * The file lives in the same storage as place photos, named only by the UUID.
 */
@Service
public class AvatarService {

    public static final int MAX_BYTES = 2 * 1024 * 1024;

    private static final Logger log = LoggerFactory.getLogger(AvatarService.class);

    public record Image(InputStream content, String contentType) {}

    private final UserRepository users;
    private final PhotoStorage storage;
    private final JdbcClient jdbc;

    public AvatarService(UserRepository users, PhotoStorage storage, JdbcClient jdbc) {
        this.users = users;
        this.storage = storage;
        this.jdbc = jdbc;
    }

    @Transactional
    public User change(UUID me, byte[] data) {
        if (data.length == 0 || data.length > MAX_BYTES) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "A foto de perfil deve ter no máximo 2 MB.");
        }
        String type = ImageType.detect(data).orElseThrow(() ->
                new BusinessException(HttpStatus.BAD_REQUEST, "Formato de foto não aceito. Use JPEG, PNG ou WebP."));
        User u = users.findById(me).orElseThrow(NotFoundException::new);
        UUID old = u.getAvatarId();
        UUID id = UUID.randomUUID();
        try {
            storage.save(id, data);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to write the profile photo", e);
        }
        afterTransaction(id, old);
        u.changeAvatar(id, type);
        users.saveAndFlush(u);
        log.info("Profile photo changed: userId={}", me);
        return u;
    }

    /** Removes the profile photo. Idempotent. */
    @Transactional
    public User remove(UUID me) {
        User u = users.findById(me).orElseThrow(NotFoundException::new);
        UUID old = u.getAvatarId();
        if (old != null) {
            afterTransaction(null, old);
            u.changeAvatar(null, null);
            log.info("Profile photo removed: userId={}", me);
        }
        return u;
    }

    /**
     * Opens a profile photo for whoever already sees that person's name: themselves, accepted friends, someone who
     * received their friend request, and friends of a place owner where they commented. Anyone else gets 404.
     */
    @Transactional(readOnly = true)
    public Image open(UUID viewer, UUID avatarId) {
        User owner = users.findByAvatarId(avatarId).orElseThrow(NotFoundException::new);
        if (!owner.getId().equals(viewer) && !seesName(viewer, owner.getId())) {
            throw new NotFoundException();
        }
        try {
            return new Image(storage.open(avatarId), owner.getAvatarType());
        } catch (IOException e) {
            log.error("Profile photo file missing: userId={}", owner.getId(), e);
            throw new NotFoundException();
        }
    }

    private boolean seesName(UUID viewer, UUID owner) {
        return Boolean.TRUE.equals(jdbc.sql("""
                SELECT EXISTS (
                    SELECT 1 FROM friendships f
                    WHERE (f.status = 'ACCEPTED' AND ((f.requester_id = :v AND f.addressee_id = :o)
                                                   OR (f.requester_id = :o AND f.addressee_id = :v)))
                       OR (f.status = 'PENDING' AND f.requester_id = :o AND f.addressee_id = :v)
                ) OR EXISTS (
                    SELECT 1 FROM place_comments c JOIN places p ON p.id = c.place_id
                    WHERE c.author_id = :o AND (p.user_id = :v OR p.user_id IN (
                        SELECT CASE WHEN f.requester_id = :v THEN f.addressee_id ELSE f.requester_id END
                        FROM friendships f
                        WHERE f.status = 'ACCEPTED' AND (f.requester_id = :v OR f.addressee_id = :v)))
                )""")
                .param("v", viewer).param("o", owner)
                .query(Boolean.class).single());
    }

    /** On commit, deletes the replaced file; on rollback, deletes the file just written. */
    private void afterTransaction(UUID written, UUID replaced) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_COMMITTED) {
                    if (replaced != null) {
                        storage.delete(replaced);
                    }
                } else if (written != null) {
                    storage.delete(written);
                }
            }
        });
    }
}
