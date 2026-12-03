package com.agendai.auth;

import com.agendai.auth.dto.AuthRequests;
import com.agendai.auth.mail.AccountMailEvents;
import com.agendai.auth.session.SessionService;
import com.agendai.auth.session.SessionService.IssuedSession;
import com.agendai.auth.token.EmailVerificationToken;
import com.agendai.auth.token.EmailVerificationTokenRepository;
import com.agendai.auth.token.PasswordResetToken;
import com.agendai.auth.token.PasswordResetTokenRepository;
import com.agendai.common.error.ApiException;
import com.agendai.security.AuthProperties;
import com.agendai.security.SecureTokens;
import com.agendai.security.audit.SecurityEventService;
import com.agendai.security.audit.SecurityEventType;
import com.agendai.security.password.PasswordPolicy;
import com.agendai.security.ratelimit.RateLimiter;
import com.agendai.user.EmailNormalizer;
import com.agendai.privacy.LegalDocuments;
import com.agendai.user.User;
import com.agendai.user.UserRepository;
import com.agendai.user.UserStatus;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Regras de autenticação. Princípios aplicados:
 *  - respostas idênticas para conta existente/inexistente (anti-enumeração);
 *  - o hash de senha é calculado em TODOS os caminhos (tempo de resposta uniforme);
 *  - tokens aleatórios de uso único, guardados apenas como hash;
 *  - rate limiting por IP e por e-mail, e bloqueio temporário progressivo.
 */
@Service
public class AuthService {

    public static final String REGISTER_MESSAGE =
            "Se o e-mail puder ser usado, você receberá um link para confirmar o cadastro.";
    public static final String FORGOT_MESSAGE =
            "Se existir uma conta com este e-mail, você receberá um link para redefinir a senha.";

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final PasswordPolicy policy;
    private final SessionService sessions;
    private final PasswordResetTokenRepository resetTokens;
    private final EmailVerificationTokenRepository verifyTokens;
    private final RateLimiter rateLimiter;
    private final SecurityEventService events;
    private final ApplicationEventPublisher publisher;
    private final AuthProperties props;
    private final Clock clock;
    /** Hash de referência para equalizar o tempo quando o e-mail não existe. */
    private final String dummyHash;

    public AuthService(UserRepository users, PasswordEncoder encoder, PasswordPolicy policy, SessionService sessions,
                       PasswordResetTokenRepository resetTokens, EmailVerificationTokenRepository verifyTokens,
                       RateLimiter rateLimiter, SecurityEventService events, ApplicationEventPublisher publisher,
                       AuthProperties props, Clock clock) {
        this.users = users;
        this.encoder = encoder;
        this.policy = policy;
        this.sessions = sessions;
        this.resetTokens = resetTokens;
        this.verifyTokens = verifyTokens;
        this.rateLimiter = rateLimiter;
        this.events = events;
        this.publisher = publisher;
        this.props = props;
        this.clock = clock;
        this.dummyHash = encoder.encode(SecureTokens.generate());
    }

    // ------------------------------------------------------------- cadastro

    @Transactional
    public void register(AuthRequests.Register req, String ip) {
        rateLimiter.check("register:ip:" + ip, props.rateLimit().registerPerIp());
        String email = EmailNormalizer.normalize(req.email());
        String fullName = req.fullName().strip();
        policy.validate(req.password(), email, fullName);
        String hash = encoder.encode(req.password()); // sempre, para tempo uniforme

        Optional<User> existing = users.findByEmail(email);
        if (existing.isPresent()) {
            User user = existing.get();
            events.record(SecurityEventType.REGISTER_EXISTING_EMAIL, user.getId(), ip);
            publisher.publishEvent(new AccountMailEvents.ExistingAccountRegistration(user.getEmail(), user.getFullName()));
            return;
        }
        Instant now = clock.instant();
        User newUser = new User(email, hash, fullName, blankToNull(req.phone()), now);
        newUser.acceptTerms(LegalDocuments.VERSION, now);
        User user = users.save(newUser);
        String token = issueVerificationToken(user, now);
        events.record(SecurityEventType.REGISTERED, user.getId(), ip);
        publisher.publishEvent(new AccountMailEvents.VerificationRequested(user.getEmail(), user.getFullName(), token));
    }

    @Transactional
    public void verifyEmail(String rawToken) {
        Instant now = clock.instant();
        EmailVerificationToken token = verifyTokens.findByTokenHashForUpdate(SecureTokens.sha256Hex(rawToken))
                .filter(t -> t.isUsable(now))
                .orElseThrow(AuthService::invalidLink);
        token.markUsed(now);
        User user = users.findById(token.getUserId()).orElseThrow(AuthService::invalidLink);
        user.markEmailVerified(now);
        events.record(SecurityEventType.EMAIL_VERIFIED, user.getId(), null);
    }

    @Transactional
    public void resendVerification(String rawEmail, String ip) {
        String email = EmailNormalizer.normalize(rawEmail);
        rateLimiter.check("verify:ip:" + ip, props.rateLimit().passwordResetPerIp());
        rateLimiter.check("verify:email:" + email, props.rateLimit().passwordResetPerEmail());
        users.findByEmail(email)
             .filter(u -> u.getStatus() == UserStatus.PENDING_VERIFICATION)
             .ifPresent(user -> {
                 Instant now = clock.instant();
                 verifyTokens.invalidateAllOfUser(user.getId(), now);
                 String token = issueVerificationToken(user, now);
                 publisher.publishEvent(new AccountMailEvents.VerificationRequested(user.getEmail(), user.getFullName(), token));
             });
    }

    // ---------------------------------------------------------------- login

    /**
     * Falhas de login precisam ser persistidas mesmo lançando exceção
     * (contador de tentativas), por isso noRollbackFor.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public LoginResult login(AuthRequests.Login req, String ip, String userAgent) {
        String email = EmailNormalizer.normalize(req.email());
        rateLimiter.check("login:ip:" + ip, props.rateLimit().loginPerIp());
        rateLimiter.check("login:email:" + email, props.rateLimit().loginPerEmail());

        Instant now = clock.instant();
        User user = users.findByEmail(email).orElse(null);
        if (user == null) {
            encoder.matches(req.password(), dummyHash);
            events.record(SecurityEventType.LOGIN_FAILED, null, ip, Map.of("reason", "unknown_email"));
            throw invalidCredentials();
        }

        boolean passwordOk = encoder.matches(req.password(), user.getPasswordHash());
        if (user.isLocked(now)) {
            events.record(SecurityEventType.LOGIN_BLOCKED_LOCKED, user.getId(), ip);
            throw invalidCredentials();
        }
        if (!passwordOk) {
            boolean locked = user.registerFailedLogin(now, props.lockout().threshold());
            events.record(locked ? SecurityEventType.ACCOUNT_LOCKED : SecurityEventType.LOGIN_FAILED, user.getId(), ip,
                    Map.of("failedCount", user.getFailedLoginCount()));
            throw invalidCredentials();
        }
        if (user.getStatus() == UserStatus.DISABLED) {
            events.record(SecurityEventType.LOGIN_FAILED, user.getId(), ip, Map.of("reason", "disabled"));
            throw invalidCredentials();
        }
        if (user.getStatus() == UserStatus.PENDING_VERIFICATION) {
            // Só é revelado a quem já provou conhecer a senha.
            events.record(SecurityEventType.LOGIN_UNVERIFIED, user.getId(), ip);
            throw new ApiException(HttpStatus.FORBIDDEN, "EMAIL_NOT_VERIFIED",
                    "Confirme seu e-mail antes de entrar. Verifique sua caixa de entrada.");
        }

        user.registerSuccessfulLogin(now);
        if (encoder.upgradeEncoding(user.getPasswordHash())) {
            user.rehashPassword(encoder.encode(req.password()));
        }
        IssuedSession session = sessions.start(user, userAgent);
        events.record(SecurityEventType.LOGIN_SUCCESS, user.getId(), ip);
        return new LoginResult(user.getId(), session);
    }

    public record LoginResult(UUID userId, IssuedSession session) {}

    // ---------------------------------------------------- recuperação de senha

    @Transactional
    public void forgotPassword(String rawEmail, String ip) {
        String email = EmailNormalizer.normalize(rawEmail);
        rateLimiter.check("forgot:ip:" + ip, props.rateLimit().passwordResetPerIp());
        rateLimiter.check("forgot:email:" + email, props.rateLimit().passwordResetPerEmail());

        users.findByEmail(email)
             .filter(u -> u.getStatus() != UserStatus.DISABLED)
             .ifPresent(user -> {
                 Instant now = clock.instant();
                 resetTokens.invalidateAllOfUser(user.getId(), now); // só o link mais recente vale
                 String raw = SecureTokens.generate();
                 resetTokens.save(new PasswordResetToken(user.getId(), SecureTokens.sha256Hex(raw),
                         now.plus(props.tokens().passwordResetTtl()), now));
                 events.record(SecurityEventType.PASSWORD_RESET_REQUESTED, user.getId(), ip);
                 publisher.publishEvent(new AccountMailEvents.PasswordResetRequested(user.getEmail(), user.getFullName(), raw));
             });
    }

    /**
     * Redefine a senha. O token só altera a SENHA da conta à qual pertence:
     * não muda e-mail, papéis nem permissões. Todas as sessões são encerradas.
     */
    @Transactional
    public void resetPassword(AuthRequests.ResetPassword req, String ip) {
        Instant now = clock.instant();
        PasswordResetToken token = resetTokens.findByTokenHashForUpdate(SecureTokens.sha256Hex(req.token()))
                .filter(t -> t.isUsable(now))
                .orElseThrow(AuthService::invalidLink);
        User user = users.findById(token.getUserId())
                .filter(u -> u.getStatus() != UserStatus.DISABLED)
                .orElseThrow(AuthService::invalidLink);

        policy.validate(req.newPassword(), user.getEmail(), user.getFullName());
        user.changePassword(encoder.encode(req.newPassword()), now);
        user.markEmailVerified(now); // quem recebeu o link comprovou ser dono do e-mail
        token.markUsed(now);
        resetTokens.invalidateAllOfUser(user.getId(), now);
        sessions.endAll(user.getId());
        events.record(SecurityEventType.PASSWORD_RESET_COMPLETED, user.getId(), ip);
        publisher.publishEvent(new AccountMailEvents.PasswordChanged(user.getEmail(), user.getFullName()));
    }

    // -------------------------------------------------------------- helpers

    private String issueVerificationToken(User user, Instant now) {
        String raw = SecureTokens.generate();
        verifyTokens.save(new EmailVerificationToken(user.getId(), SecureTokens.sha256Hex(raw),
                now.plus(props.tokens().emailVerificationTtl()), now));
        return raw;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    static ApiException invalidCredentials() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS",
                "E-mail ou senha inválidos. Se errou várias vezes, aguarde alguns minutos.");
    }

    static ApiException invalidLink() {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_TOKEN",
                "Este link é inválido ou expirou. Solicite um novo.");
    }
}
