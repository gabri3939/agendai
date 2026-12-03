package com.agendai.security.ratelimit;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import com.agendai.security.audit.AuditTrail;
import java.time.Duration;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Rate limiting por chave (token bucket). Os buckets ficam em um cache com
 * tamanho máximo e expiração, para que um atacante não esgote a memória
 * criando chaves novas.
 *
 * Limitação: estado em memória, por instância. Para múltiplas instâncias,
 * trocar por Bucket4j com backend distribuído (Redis/PostgreSQL).
 */
@Component
public class RateLimiter {

    private final Cache<String, Bucket> buckets = Caffeine.newBuilder()
            .maximumSize(200_000)
            .expireAfterAccess(Duration.ofMinutes(15))
            .build();

    private final ObjectProvider<AuditTrail> audit;

    public RateLimiter(ObjectProvider<AuditTrail> audit) {
        this.audit = audit;
    }

    /** Consome 1 ficha do bucket "key"; lança 429 se o limite por minuto foi atingido. */
    public void check(String key, int perMinute) {
        Bucket bucket = buckets.get(key + '|' + perMinute, k -> Bucket.builder()
                .addLimit(limit -> limit.capacity(perMinute).refillGreedy(perMinute, Duration.ofMinutes(1)))
                .build());
        ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
        if (!probe.isConsumed()) {
            long seconds = Math.max(1, Duration.ofNanos(probe.getNanosToWaitForRefill()).toSeconds());
            audit.ifAvailable(a -> a.rateLimited(key));
            throw new RateLimitExceededException(seconds);
        }
    }
}
