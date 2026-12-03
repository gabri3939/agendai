package com.agendai.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Remove diariamente tokens expirados/usados (minimização de dados). */
@Component
public class TokenCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(TokenCleanupJob.class);

    private final JdbcTemplate jdbc;

    public TokenCleanupJob(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Scheduled(cron = "0 15 3 * * *")
    @Transactional
    public void purge() {
        // Famílias inteiras, para não violar a FK replaced_by entre tokens da mesma sessão.
        int refresh = jdbc.update("""
            DELETE FROM refresh_tokens WHERE family_id IN (
                SELECT family_id FROM refresh_tokens
                 GROUP BY family_id
                HAVING max(expires_at) < now() - interval '1 day')""");
        int reset = jdbc.update(
            "DELETE FROM password_reset_tokens WHERE expires_at < now() - interval '1 day' OR used_at < now() - interval '1 day'");
        int verify = jdbc.update(
            "DELETE FROM email_verification_tokens WHERE expires_at < now() - interval '1 day' OR used_at < now() - interval '1 day'");
        int idem = jdbc.update("DELETE FROM idempotency_keys WHERE expires_at < now()");
        log.info("Limpeza de tokens: refresh={} reset={} verify={} idempotency={}", refresh, reset, verify, idem);
    }
}
