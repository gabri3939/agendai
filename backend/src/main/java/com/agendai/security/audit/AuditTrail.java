package com.agendai.security.audit;

import com.agendai.common.web.ClientInfo;
import com.agendai.security.AuthUser;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Atalhos de auditoria para a camada de serviço: preenchem o IP da requisição
 * atual e padronizam os detalhes (sempre com businessId). Nunca recebe dados
 * pessoais de terceiros (e-mails de convidados, nomes de clientes).
 */
@Component
public class AuditTrail {

    private final SecurityEventService events;

    /** Evita que um abuso contínuo vire uma enxurrada de escritas no banco. */
    private final Cache<String, Boolean> recentAbuse = Caffeine.newBuilder()
            .maximumSize(50_000)
            .expireAfterWrite(Duration.ofMinutes(1))
            .build();

    public AuditTrail(SecurityEventService events) {
        this.events = events;
    }

    /** Ação administrativa sobre um negócio. */
    public void admin(SecurityEventType type, AuthUser actor, UUID businessId, Map<String, ?> details) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("businessId", businessId);
        if (details != null) {
            d.putAll(details);
        }
        events.record(type, actor == null ? null : actor.id(), currentIp(), d);
    }

    /** Acesso negado por regra de autorização (BOLA/BFLA): base para alertas de sondagem. */
    public void accessDenied(AuthUser actor, String resource, UUID resourceId, String reason) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("resource", resource);
        d.put("resourceId", resourceId);
        d.put("reason", reason);
        events.record(SecurityEventType.ACCESS_DENIED, actor == null ? null : actor.id(), currentIp(), d);
    }

    /**
     * Limite de requisições excedido. Registrado no máximo uma vez por minuto
     * por regra e origem. A chave do limite pode conter e-mail, por isso só a
     * categoria (antes do primeiro ":") vai para o registro.
     */
    public void rateLimited(String limiterKey) {
        String category = limiterKey.contains(":") ? limiterKey.substring(0, limiterKey.indexOf(':')) : limiterKey;
        String ip = currentIp();
        if (recentAbuse.asMap().putIfAbsent(category + "|" + ip + "|" + limiterKey.hashCode(), Boolean.TRUE) != null) {
            return;
        }
        events.record(SecurityEventType.RATE_LIMITED, null, ip, Map.of("rule", category));
    }

    static String currentIp() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            HttpServletRequest request = attrs.getRequest();
            return ClientInfo.ip(request);
        }
        return null;
    }
}
