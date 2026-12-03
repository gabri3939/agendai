package com.agendai.scheduling.availability;

import static org.assertj.core.api.Assertions.assertThat;

import com.agendai.scheduling.availability.SlotCalculator.Busy;
import com.agendai.scheduling.availability.SlotCalculator.Query;
import com.agendai.scheduling.availability.SlotCalculator.TimeRange;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;

class SlotCalculatorTest {

    static final ZoneId SP = ZoneId.of("America/Sao_Paulo");
    static final LocalDate DAY = LocalDate.of(2030, 3, 4); // segunda-feira
    static final Instant LONG_AGO = Instant.parse("2000-01-01T00:00:00Z");
    static final Instant FAR_AHEAD = Instant.parse("2100-01-01T00:00:00Z");

    static TimeRange range(String start, String end) {
        return new TimeRange(LocalTime.parse(start), LocalTime.parse(end));
    }

    static Instant at(String localTime) {
        return DAY.atTime(LocalTime.parse(localTime)).atZone(SP).toInstant();
    }

    static List<String> localTimes(List<Instant> starts) {
        return starts.stream().map(i -> i.atZone(SP).toLocalTime().toString()).toList();
    }

    static Query query(List<TimeRange> business, List<TimeRange> pro, int duration, int buffer, int step, List<Busy> busy) {
        return new Query(DAY, SP, business, pro, duration, buffer, step, busy, LONG_AGO, FAR_AHEAD);
    }

    @Test
    void slotsRespectIntersectionOfBusinessAndProfessionalHours() {
        List<Instant> slots = SlotCalculator.availableStarts(query(
                List.of(range("09:00", "18:00")), List.of(range("10:00", "12:00")), 60, 0, 30, List.of()));
        assertThat(localTimes(slots)).containsExactly("10:00", "10:30", "11:00");
    }

    @Test
    void serviceOfOneHourAtTwoBlocksTwoThirtyForAnotherService() {
        // Exemplo da especificação: 60 min às 14h ocupa 14h–15h; 30 min às 14h30 não pode.
        List<Busy> busy = List.of(new Busy(at("14:00"), at("15:00")));
        List<Instant> slots = SlotCalculator.availableStarts(query(
                List.of(range("13:00", "17:00")), List.of(range("13:00", "17:00")), 30, 0, 30, busy));
        assertThat(localTimes(slots))
                .contains("13:00", "13:30", "15:00")
                .doesNotContain("14:00", "14:30");
    }

    @Test
    void newServiceMustEndBeforeNextAppointmentStarts() {
        List<Busy> busy = List.of(new Busy(at("11:00"), at("12:00")));
        List<Instant> slots = SlotCalculator.availableStarts(query(
                List.of(range("09:00", "13:00")), List.of(range("09:00", "13:00")), 60, 0, 15, busy));
        assertThat(localTimes(slots)).contains("10:00").doesNotContain("10:15", "10:30", "10:45");
    }

    @Test
    void bufferExtendsOccupiedPeriodButServiceMayEndAtClosing() {
        List<Busy> busy = List.of(new Busy(at("11:00"), at("12:00")));
        // 45 min + 15 de buffer = 60 ocupados: 10:00 ok, 10:15 colidiria com 11:00.
        List<Instant> slots = SlotCalculator.availableStarts(query(
                List.of(range("09:00", "18:00")), List.of(range("09:00", "18:00")), 45, 15, 15, busy));
        assertThat(localTimes(slots)).contains("10:00", "17:15").doesNotContain("10:15", "17:30");
    }

    @Test
    void lunchBreakIsRespected() {
        List<Instant> slots = SlotCalculator.availableStarts(query(
                List.of(range("09:00", "18:00")), List.of(range("09:00", "12:00"), range("13:00", "18:00")), 60, 0, 30, List.of()));
        assertThat(localTimes(slots)).contains("11:00", "13:00").doesNotContain("11:30", "12:00", "12:30");
    }

    @Test
    void minimumAndMaximumAdvanceAreApplied() {
        Query q = new Query(DAY, SP, List.of(range("09:00", "12:00")), List.of(range("09:00", "12:00")), 30, 0, 30,
                List.of(), at("10:00"), at("11:00"));
        assertThat(localTimes(SlotCalculator.availableStarts(q))).containsExactly("10:00", "10:30", "11:00");
    }

    @Test
    void noHoursMeansNoSlots() {
        assertThat(SlotCalculator.availableStarts(query(List.of(), List.of(range("09:00", "12:00")), 30, 0, 30, List.of())))
                .isEmpty();
    }

    @Test
    void skipsNonexistentLocalTimesOnDaylightSavingStart() {
        ZoneId ny = ZoneId.of("America/New_York");
        LocalDate springForward = LocalDate.of(2030, 3, 10); // 02:00 → 03:00
        Query q = new Query(springForward, ny, List.of(range("00:00", "06:00")), List.of(range("00:00", "06:00")), 30, 0, 30,
                List.of(), LONG_AGO, FAR_AHEAD);
        List<String> times = SlotCalculator.availableStarts(q).stream()
                .map(i -> i.atZone(ny).toLocalTime().toString()).toList();
        assertThat(times).contains("01:30", "03:00").doesNotContain("02:00", "02:30");
        assertThat(times).doesNotHaveDuplicates();
    }

    @Test
    void stepAlignsFromLocalMidnight() {
        List<Instant> slots = SlotCalculator.availableStarts(query(
                List.of(range("09:10", "11:00")), List.of(range("09:00", "11:00")), 30, 0, 20, List.of()));
        // 10:40 terminaria às 11:10, fora da janela.
        assertThat(localTimes(slots)).containsExactly("09:20", "09:40", "10:00", "10:20");
    }
}
