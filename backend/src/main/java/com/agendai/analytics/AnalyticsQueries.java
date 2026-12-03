package com.agendai.analytics;

import com.agendai.business.Business;
import com.agendai.business.BusinessRepository;
import com.agendai.business.access.BusinessAccess;
import com.agendai.common.error.ApiException;
import com.agendai.scheduling.availability.SlotCalculator;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Indicadores calculados a partir dos dados REAIS do banco, sempre filtrados
 * pelo negócio (business_id) e com consultas fixas e parametrizadas. Usado pelo
 * dashboard e pelas ferramentas do assistente de análise — o modelo nunca envia SQL.
 *
 * Período: datas locais do negócio [de, até] (inclusive), no máximo 366 dias.
 * Faturamento estimado: soma dos preços (snapshot) dos atendimentos não cancelados
 * e sem "não compareceu".
 */
@Service
public class AnalyticsQueries {

    public static final int MAX_PERIOD_DAYS = 366;

    private final JdbcTemplate jdbc;
    private final BusinessRepository businesses;

    public AnalyticsQueries(JdbcTemplate jdbc, BusinessRepository businesses) {
        this.jdbc = jdbc;
        this.businesses = businesses;
    }

    public record Period(UUID businessId, ZoneId zone, LocalDate from, LocalDate to, Instant start, Instant end) {
        public long days() {
            return ChronoUnit.DAYS.between(from, to) + 1;
        }
    }

    public record Summary(long total, long active, long completed, long cancelled, long noShow, long revenueCents,
                          double cancellationRate, boolean insufficientData) {}

    public record ServiceStat(String service, long bookings, long revenueCents) {}

    public record Bucket(int key, long bookings) {}

    public record Occupancy(long availableMinutes, long bookedMinutes, double rate, boolean insufficientData) {}

    public record DailyPoint(LocalDate date, long bookings, long cancelled, long revenueCents) {}

    public Period period(UUID businessId, LocalDate from, LocalDate to) {
        if (from == null || to == null || to.isBefore(from)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_RANGE", "Período inválido.");
        }
        if (ChronoUnit.DAYS.between(from, to) + 1 > MAX_PERIOD_DAYS) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_RANGE", "O período máximo é de " + MAX_PERIOD_DAYS + " dias.");
        }
        Business b = businesses.findById(businessId).orElseThrow(BusinessAccess::notFound);
        ZoneId zone = b.zoneId();
        return new Period(businessId, zone, from, to, from.atStartOfDay(zone).toInstant(), to.plusDays(1).atStartOfDay(zone).toInstant());
    }

    @Transactional(readOnly = true)
    public Summary summary(Period p) {
        return jdbc.queryForObject("""
                SELECT count(*),
                       count(*) FILTER (WHERE status IN ('PENDING','CONFIRMED')),
                       count(*) FILTER (WHERE status = 'COMPLETED'),
                       count(*) FILTER (WHERE status = 'CANCELLED'),
                       count(*) FILTER (WHERE status = 'NO_SHOW'),
                       COALESCE(sum(price_cents) FILTER (WHERE status IN ('PENDING','CONFIRMED','COMPLETED')), 0)
                  FROM appointments
                 WHERE business_id = ? AND starts_at >= ? AND starts_at < ?""",
                (rs, i) -> {
                    long total = rs.getLong(1);
                    long cancelled = rs.getLong(4);
                    return new Summary(total, rs.getLong(2), rs.getLong(3), cancelled, rs.getLong(5), rs.getLong(6),
                            total == 0 ? 0 : round((double) cancelled / total), total == 0);
                },
                p.businessId(), ts(p.start()), ts(p.end()));
    }

    /** Serviços por procura (agendamentos não cancelados). ascending=true → menos procurados primeiro. */
    @Transactional(readOnly = true)
    public List<ServiceStat> servicesByDemand(Period p, boolean ascending, int limit) {
        // A direção vem de um booleano do servidor (não de texto do cliente).
        String order = ascending ? "ASC" : "DESC";
        return jdbc.query("""
                SELECT s.name,
                       count(a.id) FILTER (WHERE a.status <> 'CANCELLED'),
                       COALESCE(sum(a.price_cents) FILTER (WHERE a.status IN ('PENDING','CONFIRMED','COMPLETED')), 0)
                  FROM services s
                  LEFT JOIN appointments a
                    ON a.service_id = s.id AND a.business_id = s.business_id AND a.starts_at >= ? AND a.starts_at < ?
                 WHERE s.business_id = ?
                 GROUP BY s.id, s.name
                 ORDER BY 2 %s, s.name
                 LIMIT ?""".formatted(order),
                (rs, i) -> new ServiceStat(rs.getString(1), rs.getLong(2), rs.getLong(3)),
                ts(p.start()), ts(p.end()), p.businessId(), Math.max(1, Math.min(limit, 50)));
    }

    /** Agendamentos (não cancelados) por hora do dia, no fuso do negócio. */
    @Transactional(readOnly = true)
    public List<Bucket> byHour(Period p) {
        return jdbc.query("""
                SELECT extract(hour FROM starts_at AT TIME ZONE ?)::int AS h, count(*)
                  FROM appointments
                 WHERE business_id = ? AND starts_at >= ? AND starts_at < ? AND status <> 'CANCELLED'
                 GROUP BY h ORDER BY h""",
                (rs, i) -> new Bucket(rs.getInt(1), rs.getLong(2)), p.zone().getId(), p.businessId(), ts(p.start()), ts(p.end()));
    }

    /** Agendamentos (não cancelados) por dia da semana (1 = segunda ... 7 = domingo). */
    @Transactional(readOnly = true)
    public List<Bucket> byWeekday(Period p) {
        return jdbc.query("""
                SELECT extract(isodow FROM starts_at AT TIME ZONE ?)::int AS d, count(*)
                  FROM appointments
                 WHERE business_id = ? AND starts_at >= ? AND starts_at < ? AND status <> 'CANCELLED'
                 GROUP BY d ORDER BY d""",
                (rs, i) -> new Bucket(rs.getInt(1), rs.getLong(2)), p.zone().getId(), p.businessId(), ts(p.start()), ts(p.end()));
    }

    /** Série diária para gráficos de evolução. Dias sem dados aparecem com zero. */
    @Transactional(readOnly = true)
    public List<DailyPoint> daily(Period p) {
        Map<LocalDate, DailyPoint> rows = new HashMap<>();
        jdbc.query("""
                SELECT (starts_at AT TIME ZONE ?)::date AS d,
                       count(*) FILTER (WHERE status <> 'CANCELLED'),
                       count(*) FILTER (WHERE status = 'CANCELLED'),
                       COALESCE(sum(price_cents) FILTER (WHERE status IN ('PENDING','CONFIRMED','COMPLETED')), 0)
                  FROM appointments
                 WHERE business_id = ? AND starts_at >= ? AND starts_at < ?
                 GROUP BY d""",
                rs -> {
                    LocalDate d = rs.getDate(1).toLocalDate();
                    rows.put(d, new DailyPoint(d, rs.getLong(2), rs.getLong(3), rs.getLong(4)));
                }, p.zone().getId(), p.businessId(), ts(p.start()), ts(p.end()));
        List<DailyPoint> series = new ArrayList<>();
        for (LocalDate d = p.from(); !d.isAfter(p.to()); d = d.plusDays(1)) {
            series.add(rows.getOrDefault(d, new DailyPoint(d, 0, 0, 0)));
        }
        return series;
    }

    /**
     * Taxa de ocupação: minutos reservados (duração dos atendimentos não
     * cancelados) ÷ minutos disponíveis (interseção do funcionamento com o
     * expediente de cada profissional ativo, menos bloqueios) no período.
     */
    @Transactional(readOnly = true)
    public Occupancy occupancy(Period p) {
        Map<Integer, List<SlotCalculator.TimeRange>> businessHours = new HashMap<>();
        jdbc.query("SELECT day_of_week, opens_at, closes_at FROM business_working_hours WHERE business_id = ?",
                rs -> {
                    businessHours.computeIfAbsent(rs.getInt(1), k -> new ArrayList<>())
                            .add(new SlotCalculator.TimeRange(rs.getObject(2, LocalTime.class), rs.getObject(3, LocalTime.class)));
                }, p.businessId());
        Map<UUID, Map<Integer, List<SlotCalculator.TimeRange>>> proHours = new HashMap<>();
        jdbc.query("""
                SELECT h.professional_id, h.day_of_week, h.starts_at, h.ends_at
                  FROM professional_working_hours h JOIN professionals pr ON pr.id = h.professional_id
                 WHERE h.business_id = ? AND pr.active""",
                rs -> {
                    proHours.computeIfAbsent(rs.getObject(1, UUID.class), k -> new HashMap<>())
                            .computeIfAbsent(rs.getInt(2), k -> new ArrayList<>())
                            .add(new SlotCalculator.TimeRange(rs.getObject(3, LocalTime.class), rs.getObject(4, LocalTime.class)));
                }, p.businessId());

        long available = 0;
        for (LocalDate d = p.from(); !d.isAfter(p.to()); d = d.plusDays(1)) {
            List<SlotCalculator.TimeRange> biz = businessHours.getOrDefault(d.getDayOfWeek().getValue(), List.of());
            for (Map<Integer, List<SlotCalculator.TimeRange>> pro : proHours.values()) {
                for (SlotCalculator.TimeRange r : intersect(biz, pro.getOrDefault(d.getDayOfWeek().getValue(), List.of()))) {
                    available += Duration.between(r.start(), r.end()).toMinutes();
                }
            }
        }
        Long blocked = jdbc.queryForObject("""
                SELECT COALESCE(sum(extract(epoch FROM (LEAST(ends_at, ?) - GREATEST(starts_at, ?))) / 60), 0)::bigint
                  FROM schedule_blocks WHERE business_id = ? AND starts_at < ? AND ends_at > ?""",
                Long.class, ts(p.end()), ts(p.start()), p.businessId(), ts(p.end()), ts(p.start()));
        available = Math.max(0, available - (blocked == null ? 0 : blocked));
        Long booked = jdbc.queryForObject("""
                SELECT COALESCE(sum(duration_minutes), 0) FROM appointments
                 WHERE business_id = ? AND starts_at >= ? AND starts_at < ? AND status <> 'CANCELLED'""",
                Long.class, p.businessId(), ts(p.start()), ts(p.end()));
        long b = booked == null ? 0 : booked;
        return new Occupancy(available, b, available == 0 ? 0 : round(Math.min(1.0, (double) b / available)), available == 0);
    }

    private static List<SlotCalculator.TimeRange> intersect(List<SlotCalculator.TimeRange> a, List<SlotCalculator.TimeRange> b) {
        List<SlotCalculator.TimeRange> out = new ArrayList<>();
        for (SlotCalculator.TimeRange x : a) {
            for (SlotCalculator.TimeRange y : b) {
                LocalTime s = x.start().isAfter(y.start()) ? x.start() : y.start();
                LocalTime e = x.end().isBefore(y.end()) ? x.end() : y.end();
                if (s.isBefore(e)) {
                    out.add(new SlotCalculator.TimeRange(s, e));
                }
            }
        }
        return out;
    }

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }

    private static Timestamp ts(Instant i) {
        return Timestamp.from(i);
    }
}
