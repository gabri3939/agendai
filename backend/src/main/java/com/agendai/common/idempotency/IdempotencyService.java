package com.agendai.common.idempotency;

import com.agendai.common.error.ApiException;
import com.agendai.security.SecureTokens;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Idempotência de operações críticas (header Idempotency-Key).
 *
 * O registro da chave é inserido NA MESMA transação da operação:
 *  - se a operação for concluída, a chave e a resposta são gravadas juntas;
 *  - se falhar (ex.: horário ocupado), tudo é desfeito e a chave pode ser reutilizada;
 *  - duas requisições simultâneas com a mesma chave: o INSERT da segunda espera
 *    a primeira terminar (índice único) e então devolve a resposta gravada.
 * A mesma chave com um corpo DIFERENTE é rejeitada (422).
 */
@Service
public class IdempotencyService {

    public static final String KEY_PATTERN = "^[A-Za-z0-9_-]{8,100}$";

    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public IdempotencyService(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    public record Stored(int status, String body) {}

    /** @return resposta gravada anteriormente para esta chave (replay), ou vazio se a operação deve prosseguir. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Stored> begin(UUID userId, String key, String operation, Object request) {
        if (key == null || !key.matches(KEY_PATTERN)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "IDEMPOTENCY_KEY_REQUIRED",
                    "Envie o header Idempotency-Key (8 a 100 caracteres: letras, números, - ou _).");
        }
        String hash = hash(request);
        jdbc.update("DELETE FROM idempotency_keys WHERE user_id = ? AND idem_key = ? AND expires_at < now()", userId, key);
        int inserted = jdbc.update("""
                INSERT INTO idempotency_keys (user_id, idem_key, operation, request_hash, expires_at)
                VALUES (?, ?, ?, ?, now() + interval '24 hours')
                ON CONFLICT (user_id, idem_key) DO NOTHING""", userId, key, operation, hash);
        if (inserted == 1) {
            return Optional.empty();
        }
        List<Object[]> rows = jdbc.query(
                "SELECT operation, request_hash, response_status, response_body::text FROM idempotency_keys WHERE user_id = ? AND idem_key = ?",
                (rs, i) -> new Object[] {rs.getString(1), rs.getString(2), rs.getObject(3), rs.getString(4)}, userId, key);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.CONFLICT, "IDEMPOTENCY_RETRY", "Tente novamente.");
        }
        Object[] row = rows.getFirst();
        if (!operation.equals(row[0]) || !hash.equals(row[1])) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "IDEMPOTENCY_KEY_REUSED",
                    "Esta Idempotency-Key já foi usada com outros dados. Gere uma nova chave.");
        }
        if (row[2] == null) {
            throw new ApiException(HttpStatus.CONFLICT, "IDEMPOTENCY_IN_PROGRESS", "Requisição em processamento.");
        }
        return Optional.of(new Stored(((Number) row[2]).intValue(), (String) row[3]));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void complete(UUID userId, String key, int status, Object response) {
        try {
            jdbc.update("UPDATE idempotency_keys SET response_status = ?, response_body = ?::jsonb WHERE user_id = ? AND idem_key = ?",
                    status, mapper.writeValueAsString(response), userId, key);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    public <T> T read(Stored stored, Class<T> type) {
        try {
            return mapper.readValue(stored.body(), type);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private String hash(Object request) {
        try {
            return SecureTokens.sha256Hex(mapper.writeValueAsString(request));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
