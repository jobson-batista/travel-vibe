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
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Signup, login, logout and the logged-in user's data. */
@RestController
public class AuthController {

    private static final Logger log = LoggerFactory.getLogger(AuthController.class);
    private static final int MAX_SIGNUPS_PER_IP = 10;

    public record SignupRequest(
            @NotBlank @Size(min = 2, max = 60) String name,
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(min = 10, max = 128) String password) {}

    public record LoginRequest(
            @NotBlank @Size(max = 254) String email,
            @NotBlank @Size(max = 128) String password) {}

    public record MeResponse(String id, String name, String email, String avatarId) {
        public static MeResponse of(User u) {
            return new MeResponse(u.getId().toString(), u.getName(), u.getEmail(),
                    u.getAvatarId() == null ? null : u.getAvatarId().toString());
        }
    }

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final SecurityContextRepository contextRepository;
    private final RateLimiter rateLimiter;
    private final TravelProperties props;
    private final Clock clock;
    private final String dummyHash;

    public AuthController(UserRepository users, PasswordEncoder passwordEncoder,
                          SecurityContextRepository contextRepository, RateLimiter rateLimiter,
                          TravelProperties props, Clock clock) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.contextRepository = contextRepository;
        this.rateLimiter = rateLimiter;
        this.props = props;
        this.clock = clock;
        // Used when the email does not exist, so response time does not reveal whether an account exists.
        this.dummyHash = passwordEncoder.encode("dummy-password-for-constant-time");
    }

    /** Hands out the CSRF token (also set in the XSRF-TOKEN cookie) for the frontend to send as a header. */
    @GetMapping("/api/csrf")
    public Map<String, String> csrf(CsrfToken token) {
        return Map.of("header", token.getHeaderName(), "token", token.getToken());
    }

    @PostMapping("/api/auth/signup")
    @ResponseStatus(HttpStatus.CREATED)
    public MeResponse signup(@Valid @RequestBody SignupRequest request,
                             HttpServletRequest req, HttpServletResponse res) {
        String key = "signup:" + req.getRemoteAddr();
        if (rateLimiter.isBlocked(key)) {
            throw new BusinessException(HttpStatus.TOO_MANY_REQUESTS, "Muitas tentativas. Tente mais tarde.");
        }
        rateLimiter.record(key, MAX_SIGNUPS_PER_IP);

        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (users.findByEmail(email).isPresent()) {
            throw new BusinessException(HttpStatus.CONFLICT, "Este e-mail já está cadastrado.");
        }
        User u = new User(email, request.name().trim(), passwordEncoder.encode(request.password()), clock.instant());
        try {
            users.saveAndFlush(u);
        } catch (DataIntegrityViolationException e) {
            throw new BusinessException(HttpStatus.CONFLICT, "Este e-mail já está cadastrado.");
        }
        log.info("User signed up: userId={}", u.getId());
        startSession(u, req, res);
        return MeResponse.of(u);
    }

    @PostMapping("/api/auth/login")
    public MeResponse login(@Valid @RequestBody LoginRequest request,
                            HttpServletRequest req, HttpServletResponse res) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        String ip = req.getRemoteAddr();
        String accountKey = "login:" + ip + ":" + email;
        String ipKey = "login-ip:" + ip;
        if (rateLimiter.isBlocked(accountKey) || rateLimiter.isBlocked(ipKey)) {
            log.warn("Login blocked after too many attempts: ip={}", ip);
            throw new BusinessException(HttpStatus.TOO_MANY_REQUESTS,
                    "Muitas tentativas. Aguarde alguns minutos e tente de novo.");
        }

        Optional<User> user = users.findByEmail(email);
        boolean ok = passwordEncoder.matches(request.password(), user.map(User::getPasswordHash).orElse(dummyHash))
                && user.isPresent();
        if (!ok) {
            rateLimiter.record(accountKey, props.loginMaxAttempts());
            rateLimiter.record(ipKey, props.loginMaxAttempts() * 4);
            log.warn("Failed login: ip={}", ip);
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "E-mail ou senha incorretos.");
        }
        rateLimiter.reset(accountKey);
        User u = user.get();
        startSession(u, req, res);
        log.info("Login: userId={} ip={}", u.getId(), ip);
        return MeResponse.of(u);
    }

    @PostMapping("/api/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(HttpServletRequest req, HttpServletResponse res, Authentication authentication) {
        new SecurityContextLogoutHandler().logout(req, res, authentication);
    }

    @GetMapping("/api/me")
    public MeResponse me(@AuthenticationPrincipal CurrentUser me) {
        User u = users.findById(me.id())
                .orElseThrow(() -> new BusinessException(HttpStatus.UNAUTHORIZED, "Faça login para continuar."));
        return MeResponse.of(u);
    }

    private void startSession(User u, HttpServletRequest req, HttpServletResponse res) {
        // New session id on every login (prevents session fixation).
        if (req.getSession(false) != null) {
            req.changeSessionId();
        }
        var authentication = UsernamePasswordAuthenticationToken.authenticated(
                new CurrentUser(u.getId(), u.getName()), null, List.of(new SimpleGrantedAuthority("ROLE_USER")));
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        contextRepository.saveContext(context, req, res);
    }
}
