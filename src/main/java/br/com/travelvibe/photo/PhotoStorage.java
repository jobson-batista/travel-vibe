package br.com.travelvibe.photo;

import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;

/** Where photo files live. Local disk in development; S3 when deployed to AWS (task 12). */
public interface PhotoStorage {

    void save(UUID id, byte[] data) throws IOException;

    InputStream open(UUID id) throws IOException;

    void delete(UUID id);
}
