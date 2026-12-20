package br.com.travelvibe.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.com.travelvibe.common.NotFoundException;
import br.com.travelvibe.photo.PhotoStorage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class AvatarServiceTest {

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};

    private final UserRepository users = mock(UserRepository.class);
    private final PhotoStorage storage = mock(PhotoStorage.class);
    private final JdbcClient jdbc = mock(JdbcClient.class);
    private final JdbcClient.StatementSpec statement = mock(JdbcClient.StatementSpec.class, RETURNS_SELF);
    @SuppressWarnings("unchecked")
    private final JdbcClient.MappedQuerySpec<Boolean> query = mock(JdbcClient.MappedQuerySpec.class);
    private final AvatarService service = new AvatarService(users, storage, jdbc);

    private final User ana = new User("ana@x.com", "Ana", "ana", "h", Instant.EPOCH);

    @BeforeEach
    void setUp() {
        when(users.findById(ana.getId())).thenReturn(Optional.of(ana));
        when(jdbc.sql(anyString())).thenReturn(statement);
        when(statement.query(Boolean.class)).thenReturn(query);
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach
    void tearDown() {
        TransactionSynchronizationManager.clearSynchronization();
    }

    private static void finish(int status) {
        TransactionSynchronizationManager.getSynchronizations().forEach(s -> s.afterCompletion(status));
    }

    @Test
    void aNewPhotoGetsANewIdAndTheOldFileGoesAfterCommit() throws IOException {
        UUID old = UUID.randomUUID();
        ana.changeAvatar(old, "image/jpeg");
        service.change(ana.getId(), PNG);
        assertThat(ana.getAvatarId()).isNotEqualTo(old);
        assertThat(ana.getAvatarType()).isEqualTo("image/png");
        verify(storage).save(ana.getAvatarId(), PNG);
        finish(TransactionSynchronization.STATUS_COMMITTED);
        verify(storage).delete(old);
        verify(storage, never()).delete(ana.getAvatarId());
    }

    @Test
    void theFirstPhotoHasNothingToDelete() {
        service.change(ana.getId(), PNG);
        finish(TransactionSynchronization.STATUS_COMMITTED);
        verify(storage, never()).delete(any());
    }

    @Test
    void aFailedTransactionDeletesTheNewFile() {
        service.change(ana.getId(), PNG);
        UUID written = ana.getAvatarId();
        finish(TransactionSynchronization.STATUS_ROLLED_BACK);
        verify(storage).delete(written);
    }

    @Test
    void refusesBigEmptyOrFakeImages() throws IOException {
        assertThatThrownBy(() -> service.change(ana.getId(), new byte[0])).hasMessage("A foto de perfil deve ter no máximo 2 MB.");
        assertThatThrownBy(() -> service.change(ana.getId(), new byte[AvatarService.MAX_BYTES + 1]))
                .hasMessage("A foto de perfil deve ter no máximo 2 MB.");
        assertThatThrownBy(() -> service.change(ana.getId(), "GIF89a".getBytes()))
                .hasMessage("Formato de foto não aceito. Use JPEG, PNG ou WebP.");
        doThrow(new IOException("disk")).when(storage).save(any(), any());
        assertThatThrownBy(() -> service.change(ana.getId(), PNG)).isInstanceOf(UncheckedIOException.class);
    }

    @Test
    void removingDeletesTheFileAfterCommitAndTwiceIsFine() {
        UUID old = UUID.randomUUID();
        ana.changeAvatar(old, "image/jpeg");
        service.remove(ana.getId());
        assertThat(ana.getAvatarId()).isNull();
        finish(TransactionSynchronization.STATUS_COMMITTED);
        verify(storage).delete(old);

        service.remove(ana.getId());
        finish(TransactionSynchronization.STATUS_ROLLED_BACK); // nothing was written: nothing to undo
        verify(storage).delete(any());
    }

    @Test
    void thePhotoIsSeenByItsOwnerAndByWhoAlreadySeesTheName() throws IOException {
        UUID avatar = UUID.randomUUID();
        ana.changeAvatar(avatar, "image/png");
        when(users.findByAvatarId(avatar)).thenReturn(Optional.of(ana));
        when(storage.open(avatar)).thenReturn(new ByteArrayInputStream(PNG));

        assertThat(service.open(ana.getId(), avatar).contentType()).isEqualTo("image/png");
        verify(jdbc, never()).sql(anyString()); // the owner needs no lookup

        when(query.single()).thenReturn(true);
        assertThat(service.open(UUID.randomUUID(), avatar).contentType()).isEqualTo("image/png");

        when(query.single()).thenReturn(false);
        assertThatThrownBy(() -> service.open(UUID.randomUUID(), avatar)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.open(ana.getId(), UUID.randomUUID())).isInstanceOf(NotFoundException.class);

        when(storage.open(avatar)).thenThrow(new IOException("missing"));
        assertThatThrownBy(() -> service.open(ana.getId(), avatar)).isInstanceOf(NotFoundException.class);
    }
}
