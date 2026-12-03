package com.agendai.catalog;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Tabela N:N profissional ↔ serviço. Sempre grava o business_id: a FK
 * composta no banco garante que ambos pertencem ao MESMO negócio.
 */
@Repository
public class ProfessionalServiceLinks {

    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate named;

    public ProfessionalServiceLinks(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        this.named = new NamedParameterJdbcTemplate(jdbc);
    }

    public void replaceServicesOf(UUID businessId, UUID professionalId, Set<UUID> serviceIds) {
        jdbc.update("DELETE FROM professional_services WHERE professional_id = ?", professionalId);
        if (!serviceIds.isEmpty()) {
            jdbc.batchUpdate("INSERT INTO professional_services (business_id, professional_id, service_id) VALUES (?, ?, ?)",
                    serviceIds.stream().map(s -> new Object[] {businessId, professionalId, s}).toList());
        }
    }

    public void replaceProfessionalsOf(UUID businessId, UUID serviceId, Set<UUID> professionalIds) {
        jdbc.update("DELETE FROM professional_services WHERE service_id = ?", serviceId);
        if (!professionalIds.isEmpty()) {
            jdbc.batchUpdate("INSERT INTO professional_services (business_id, professional_id, service_id) VALUES (?, ?, ?)",
                    professionalIds.stream().map(p -> new Object[] {businessId, p, serviceId}).toList());
        }
    }

    /** serviceId → ids dos profissionais que o oferecem, para o negócio. */
    public Map<UUID, List<UUID>> professionalsByService(UUID businessId) {
        return group(jdbc.query("SELECT service_id, professional_id FROM professional_services WHERE business_id = ?",
                (rs, i) -> new UUID[] {rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)}, businessId));
    }

    /** professionalId → ids dos serviços que oferece, para o negócio. */
    public Map<UUID, List<UUID>> servicesByProfessional(UUID businessId) {
        return group(jdbc.query("SELECT professional_id, service_id FROM professional_services WHERE business_id = ?",
                (rs, i) -> new UUID[] {rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)}, businessId));
    }

    public boolean offers(UUID professionalId, UUID serviceId) {
        Integer n = jdbc.queryForObject(
                "SELECT count(*) FROM professional_services WHERE professional_id = ? AND service_id = ?",
                Integer.class, professionalId, serviceId);
        return n != null && n > 0;
    }

    public long countProfessionalsInBusiness(UUID businessId, Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return 0;
        }
        Long n = named.queryForObject("SELECT count(*) FROM professionals WHERE business_id = :b AND id IN (:ids)",
                new MapSqlParameterSource("b", businessId).addValue("ids", ids), Long.class);
        return n == null ? 0 : n;
    }

    private static Map<UUID, List<UUID>> group(List<UUID[]> rows) {
        Map<UUID, List<UUID>> map = new HashMap<>();
        for (UUID[] r : rows) {
            map.computeIfAbsent(r[0], k -> new java.util.ArrayList<>()).add(r[1]);
        }
        return map;
    }
}
