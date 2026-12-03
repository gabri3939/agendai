package com.agendai.scheduling.availability;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Cálculo PURO de horários disponíveis de um profissional em um dia
 * (sem banco, sem relógio do sistema). É usado tanto para exibir horários
 * quanto para REVALIDAR um horário no momento da confirmação, garantindo
 * que as duas operações sigam exatamente a mesma regra.
 *
 * Regras:
 *  - janelas de trabalho = interseção entre funcionamento do negócio e
 *    expediente do profissional naquele dia da semana (hora local);
 *  - candidatos alinhados ao passo (slotStep) a partir da meia-noite local;
 *  - o ATENDIMENTO [início, início+duração] precisa caber na janela;
 *  - o período OCUPADO [início, início+duração+buffer) não pode se sobrepor a
 *    agendamentos ativos (que já incluem o buffer deles) nem a bloqueios;
 *  - início ≥ agora + antecedência mínima e ≤ agora + antecedência máxima;
 *  - fuso do negócio: horários locais inexistentes (início do horário de
 *    verão) são ignorados; em horários repetidos (fim do horário de verão)
 *    vale a primeira ocorrência.
 */
public final class SlotCalculator {

    private SlotCalculator() {}

    public record TimeRange(LocalTime start, LocalTime end) {}

    /** Intervalo semiaberto [start, end) em instantes absolutos. */
    public record Busy(Instant start, Instant end) {
        boolean overlaps(Instant s, Instant e) {
            return start.isBefore(e) && end.isAfter(s);
        }
    }

    public record Query(LocalDate date, ZoneId zone, List<TimeRange> businessHours, List<TimeRange> professionalHours,
                        int durationMinutes, int bufferMinutes, int stepMinutes, List<Busy> busy,
                        Instant earliestStart, Instant latestStart) {}

    public static List<Instant> availableStarts(Query q) {
        List<TimeRange> windows = intersect(q.businessHours(), q.professionalHours());
        List<Instant> result = new ArrayList<>();
        if (windows.isEmpty()) {
            return result;
        }
        Duration service = Duration.ofMinutes(q.durationMinutes());
        Duration occupied = Duration.ofMinutes((long) q.durationMinutes() + q.bufferMinutes());

        for (int minuteOfDay = 0; minuteOfDay < 24 * 60; minuteOfDay += q.stepMinutes()) {
            LocalTime localStart = LocalTime.ofSecondOfDay(minuteOfDay * 60L);
            LocalTime localEnd = localStart.plus(service);
            if (!localEnd.isAfter(localStart)) {
                continue; // atravessaria a meia-noite (faixas terminam no máx. às 23:55)
            }
            if (!fitsInSomeWindow(windows, localStart, localEnd)) {
                continue;
            }
            ZonedDateTime zoned = q.date().atTime(localStart).atZone(q.zone());
            if (!zoned.toLocalTime().equals(localStart)) {
                continue; // horário local inexistente (salto do horário de verão)
            }
            Instant start = zoned.toInstant();
            if (start.isBefore(q.earliestStart()) || start.isAfter(q.latestStart())) {
                continue;
            }
            Instant occupiedEnd = start.plus(occupied);
            if (q.busy().stream().noneMatch(b -> b.overlaps(start, occupiedEnd))) {
                result.add(start);
            }
        }
        return result;
    }

    private static boolean fitsInSomeWindow(List<TimeRange> windows, LocalTime start, LocalTime end) {
        for (TimeRange w : windows) {
            if (!start.isBefore(w.start()) && !end.isAfter(w.end())) {
                return true;
            }
        }
        return false;
    }

    /** Interseção de dois conjuntos de faixas do mesmo dia. */
    static List<TimeRange> intersect(List<TimeRange> a, List<TimeRange> b) {
        List<TimeRange> out = new ArrayList<>();
        for (TimeRange x : a) {
            for (TimeRange y : b) {
                LocalTime start = x.start().isAfter(y.start()) ? x.start() : y.start();
                LocalTime end = x.end().isBefore(y.end()) ? x.end() : y.end();
                if (start.isBefore(end)) {
                    out.add(new TimeRange(start, end));
                }
            }
        }
        out.sort(Comparator.comparing(TimeRange::start));
        return out;
    }
}
