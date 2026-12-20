package br.com.travelvibe.photo;

import br.com.travelvibe.config.TravelProperties;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Photos in a local folder; the file name is just the UUID (no user input in the path). */
@Component
public class LocalPhotoStorage implements PhotoStorage {

    private static final Logger log = LoggerFactory.getLogger(LocalPhotoStorage.class);

    private final Path root;

    public LocalPhotoStorage(TravelProperties props) {
        this.root = Path.of(props.photosDir()).toAbsolutePath().normalize();
        try {
            Files.createDirectories(root);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not create the photos folder " + root, e);
        }
    }

    private Path path(UUID id) {
        return root.resolve(id.toString());
    }

    @Override
    public void save(UUID id, byte[] data) throws IOException {
        Path temp = Files.createTempFile(root, "upload-", ".tmp");
        try {
            Files.write(temp, data);
            Files.move(temp, path(id), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    @Override
    public InputStream open(UUID id) throws IOException {
        return Files.newInputStream(path(id));
    }

    @Override
    public void delete(UUID id) {
        try {
            Files.deleteIfExists(path(id));
        } catch (IOException e) {
            log.warn("Could not delete photo file {}", id, e);
        }
    }
}
