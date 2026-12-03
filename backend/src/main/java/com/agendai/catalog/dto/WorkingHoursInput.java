package com.agendai.catalog.dto;

import com.agendai.common.error.ApiException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import org.springframework.http.HttpStatus;

/**
 * Semana de horários (substitui a grade inteira). Cada faixa: dia ISO
 * (1 = segunda ... 7 = domingo), início e fim em hora local, múltiplos de 5 min.
 */
public record WorkingHoursInput(@NotNull @Size(max = 28) List<@Valid @NotNull Range> ranges) {

    public record Range(@NotNull @Min(1) @Max(7) Integer dayOfWeek, @NotNull LocalTime start, @NotNull LocalTime end) {}

    /** Validações que dependem de mais de um campo/faixa. */
    public List<Range> validated() {
        for (Range r : ranges) {
            if (!r.end().isAfter(r.start())) {
                throw invalid("O horário final deve ser depois do inicial.");
            }
            if (!aligned(r.start()) || !aligned(r.end())) {
                throw invalid("Use horários em múltiplos de 5 minutos.");
            }
        }
        List<Range> sorted = ranges.stream()
                .sorted(Comparator.comparing(Range::dayOfWeek).thenComparing(Range::start))
                .toList();
        for (int i = 1; i < sorted.size(); i++) {
            Range prev = sorted.get(i - 1);
            Range cur = sorted.get(i);
            if (prev.dayOfWeek().equals(cur.dayOfWeek()) && cur.start().isBefore(prev.end())) {
                throw invalid("Há faixas de horário sobrepostas no mesmo dia.");
            }
        }
        return sorted;
    }

    private static boolean aligned(LocalTime t) {
        return t.getSecond() == 0 && t.getNano() == 0 && t.getMinute() % 5 == 0;
    }

    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_WORKING_HOURS", message);
    }
}
