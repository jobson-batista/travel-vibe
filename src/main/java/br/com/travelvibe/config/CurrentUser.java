package br.com.travelvibe.config;

import java.io.Serial;
import java.io.Serializable;
import java.security.Principal;
import java.util.UUID;

/** The session user. Stored (serialized) in the session table; holds no sensitive data. */
public record CurrentUser(UUID id, String name) implements Principal, Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Override
    public String getName() {
        return id.toString();
    }
}
