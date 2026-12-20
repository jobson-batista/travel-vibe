package br.com.travelvibe.user;

import br.com.travelvibe.common.BusinessException;
import br.com.travelvibe.common.RateLimiter;
import br.com.travelvibe.config.CurrentUser;
import br.com.travelvibe.config.TravelProperties;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Locale;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The signed-in user edits their own data. Changing the email or the password asks for the current password. */
@RestController
public class AccountController {

    private static final Logger log = LoggerFactory.getLogger(AccountController.class);
    private static final int MAX_CHANGES = 30;

    public record ProfileRequest(
            @NotBlank @Size(min = 2, max = 60) String name,
            @NotBlank @Size(max = 31) String username,
            @NotBlank @Email @Size(max = 254) String email,
            @Size(max = 128) String currentPassword) {}

    public record PasswordRequest(
            @NotBlank @Size(max = 128) String currentPassword,
            @NotBlank @Size(min = 10, max = 128) String newPassword) {}

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final RateLimiter rateLimiter;
    private final TravelProperties props;
    private final AuthController auth;
    private final FindByIndexNameSessionRepository<?> sessions;

    public AccountController(UserRepository users, PasswordEncoder passwordEncoder, RateLimiter rateLimiter,
                             TravelProperties props, AuthController auth,
                             FindByIndexNameSessionRepository<?> sessions) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.rateLimiter = rateLimiter;
        this.props = props;
        this.auth = auth;
        this.sessions = sessions;
    }

    @PutMapping("/api/me")
    @Transactional
    public AuthController.MeResponse update(@AuthenticationPrincipal CurrentUser me,
                                            @Valid @RequestBody ProfileRequest request,
                                            HttpServletRequest req, HttpServletResponse res) {
        limit(me.id());
        User u = users.findById(me.id())
                .orElseThrow(() -> new BusinessException(HttpStatus.UNAUTHORIZED, "Faça login para continuar."));
        String name = request.name().strip();
        String username = Usernames.check(request.username());
        String email = request.email().strip().toLowerCase(Locale.ROOT);
        if (name.length() < 2) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "O nome deve ter pelo menos 2 letras.");
        }
        boolean emailChanged = !email.equalsIgnoreCase(u.getEmail());
        if (emailChanged) {
            confirmPassword(u, request.currentPassword(), "Para trocar o e-mail, informe sua senha atual.");
            if (users.findByEmail(email).isPresent()) {
                throw new BusinessException(HttpStatus.CONFLICT, "Este e-mail já está cadastrado.");
            }
        }
        if (!username.equals(u.getUsername()) && users.findByUsername(username).isPresent()) {
            throw new BusinessException(HttpStatus.CONFLICT, Usernames.TAKEN);
        }
        u.updateProfile(name, username, email);
        try {
            users.saveAndFlush(u);
        } catch (DataIntegrityViolationException e) {
            throw new BusinessException(HttpStatus.CONFLICT, "Este e-mail ou nome de usuário já está cadastrado.");
        }
        auth.startSession(u, req, res);
        log.info("Profile updated: userId={} emailChanged={}", u.getId(), emailChanged);
        return AuthController.MeResponse.of(u);
    }

    /** Changes the password and ends every other session of this user (other phones must sign in again). */
    @PutMapping("/api/me/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void changePassword(@AuthenticationPrincipal CurrentUser me, @Valid @RequestBody PasswordRequest request,
                               HttpServletRequest req, HttpServletResponse res) {
        limit(me.id());
        User u = users.findById(me.id())
                .orElseThrow(() -> new BusinessException(HttpStatus.UNAUTHORIZED, "Faça login para continuar."));
        confirmPassword(u, request.currentPassword(), "Informe sua senha atual.");
        u.changePassword(passwordEncoder.encode(request.newPassword()));
        users.saveAndFlush(u);
        // Ends the others first: the stored row of this session still has the id it had when the request arrived.
        String current = req.getSession().getId();
        sessions.findByPrincipalName(u.getId().toString()).keySet().stream()
                .filter(id -> !id.equals(current))
                .forEach(sessions::deleteById);
        auth.startSession(u, req, res); // then a new session id for this device
        log.info("Password changed, other sessions ended: userId={}", u.getId());
    }

    private void confirmPassword(User u, String password, String missing) {
        if (password == null || password.isEmpty()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, missing);
        }
        String key = "reauth:" + u.getId();
        if (rateLimiter.isBlocked(key)) {
            throw new BusinessException(HttpStatus.TOO_MANY_REQUESTS,
                    "Muitas tentativas. Aguarde alguns minutos e tente de novo.");
        }
        if (!passwordEncoder.matches(password, u.getPasswordHash())) {
            rateLimiter.record(key, props.loginMaxAttempts());
            log.warn("Wrong current password on account change: userId={}", u.getId());
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Senha atual incorreta.");
        }
        rateLimiter.reset(key);
    }

    private void limit(UUID me) {
        String key = "account:" + me;
        if (rateLimiter.isBlocked(key)) {
            throw new BusinessException(HttpStatus.TOO_MANY_REQUESTS, "Muitas alterações. Tente mais tarde.");
        }
        rateLimiter.record(key, MAX_CHANGES);
    }
}
