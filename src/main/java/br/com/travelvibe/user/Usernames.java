package br.com.travelvibe.user;

import br.com.travelvibe.common.BusinessException;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;

/** Username rules, shared by signup and profile editing. */
public final class Usernames {

    /** After {@link #normalize}: lower case, never contains "@". */
    private static final Pattern VALID = Pattern.compile("^[a-z0-9][a-z0-9._]{2,29}$");
    public static final String MESSAGE =
            "O nome de usuário deve ter de 3 a 30 caracteres: letras sem acento, números, ponto ou _.";

    public static final String TAKEN = "Este nome de usuário já está em uso.";

    private Usernames() {}

    /** Normalizes and validates; 400 with a readable message when invalid. */
    public static String check(String raw) {
        String u = raw == null ? "" : normalize(raw);
        if (!VALID.matcher(u).matches()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, MESSAGE);
        }
        return u;
    }

    public static String normalize(String raw) {
        String s = raw.strip().toLowerCase(Locale.ROOT);
        return s.startsWith("@") ? s.substring(1) : s;
    }
}
