package com.agendai.analytics;

import com.agendai.analytics.AnalyticsQueries.Bucket;
import com.agendai.analytics.AnalyticsQueries.DailyPoint;
import com.agendai.analytics.AnalyticsQueries.Occupancy;
import com.agendai.analytics.AnalyticsQueries.Period;
import com.agendai.analytics.AnalyticsQueries.ServiceStat;
import com.agendai.analytics.AnalyticsQueries.Summary;
import com.agendai.business.access.BusinessAccess;
import com.agendai.security.AuthUser;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Indicadores do dashboard administrativo (somente ADMIN do negócio). */
@Service
public class DashboardService {

    private final AnalyticsQueries queries;
    private final BusinessAccess access;
    private final Clock clock;

    public DashboardService(AnalyticsQueries queries, BusinessAccess access, Clock clock) {
        this.queries = queries;
        this.access = access;
        this.clock = clock;
    }

    public record Dashboard(LocalDate from, LocalDate to, String timezone, Summary summary, Summary previous,
                            Occupancy occupancy, List<ServiceStat> topServices, List<Bucket> byHour,
                            List<Bucket> byWeekday, List<DailyPoint> daily) {}

    @Transactional(readOnly = true)
    public Dashboard dashboard(AuthUser user, UUID businessId, LocalDate from, LocalDate to) {
        access.requireAdmin(user, businessId);
        // Padrão: últimos 30 dias (no fuso do negócio).
        Period probe = queries.period(businessId, LocalDate.now(clock), LocalDate.now(clock));
        LocalDate today = LocalDate.now(clock.withZone(probe.zone()));
        LocalDate end = to != null ? to : today;
        LocalDate start = from != null ? from : end.minusDays(29);
        Period p = queries.period(businessId, start, end);

        long days = ChronoUnit.DAYS.between(start, end) + 1;
        Period previous = queries.period(businessId, start.minusDays(days), start.minusDays(1));

        return new Dashboard(start, end, p.zone().getId(), queries.summary(p), queries.summary(previous),
                queries.occupancy(p), queries.servicesByDemand(p, false, 6), fillHours(queries.byHour(p)),
                fillWeekdays(queries.byWeekday(p)), queries.daily(p));
    }

    /** Horas de 0 a 23 sem lacunas (horas sem agendamento = 0), recortadas ao intervalo com dados. */
    private static List<Bucket> fillHours(List<Bucket> raw) {
        if (raw.isEmpty()) {
            return List.of();
        }
        Map<Integer, Long> byKey = raw.stream().collect(Collectors.toMap(Bucket::key, Bucket::bookings));
        int min = raw.stream().mapToInt(Bucket::key).min().orElse(0);
        int max = raw.stream().mapToInt(Bucket::key).max().orElse(23);
        List<Bucket> out = new ArrayList<>();
        for (int h = min; h <= max; h++) {
            out.add(new Bucket(h, byKey.getOrDefault(h, 0L)));
        }
        return out;
    }

    private static List<Bucket> fillWeekdays(List<Bucket> raw) {
        Map<Integer, Long> byKey = raw.stream().collect(Collectors.toMap(Bucket::key, Bucket::bookings));
        List<Bucket> out = new ArrayList<>();
        for (int d = 1; d <= 7; d++) {
            out.add(new Bucket(d, byKey.getOrDefault(d, 0L)));
        }
        return out;
    }
}
