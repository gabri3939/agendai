package com.agendai.scheduling;

import static org.assertj.core.api.Assertions.assertThat;

import com.agendai.common.error.ApiException;
import com.agendai.scheduling.AppointmentHistory.Source;
import com.agendai.scheduling.dto.SchedulingDtos.BookingRequest;
import com.agendai.security.AuthUser;
import com.agendai.support.SchedulingTestBase;
import com.agendai.support.WebClient;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Concorrência REAL: várias threads, cada uma com sua transação e conexão,
 * disparadas ao mesmo tempo (CountDownLatch) contra o PostgreSQL.
 * Uma consulta de disponibilidade bem-sucedida NÃO garante a reserva: só a
 * revalidação com trava + restrição do banco garantem.
 */
class BookingConcurrencyIT extends SchedulingTestBase {

    @Autowired
    AppointmentService appointments;

    @Autowired
    JdbcTemplate jdbc;

    sealed interface Outcome permits Booked, Rejected {}
    record Booked(UUID appointmentId, UUID professionalId) implements Outcome {}
    record Rejected(String code) implements Outcome {}

    @Test
    void twoCustomersSameSlotOnlyOneWins() throws Exception {
        Scenario s = bookableBusiness();
        // Ambos viram o horário livre antes de reservar.
        assertThat(availableTimes(s, s.professionalId())).contains("10:00");

        List<Outcome> outcomes = race(customers(2), user -> request(s, s.professionalId(), s.at(10, 0)));

        assertThat(booked(outcomes)).hasSize(1);
        assertThat(rejected(outcomes)).containsExactly("SLOT_UNAVAILABLE");
        assertConsistent(s, 1);
    }

    @Test
    void manyCustomersSameSlot() throws Exception {
        Scenario s = bookableBusiness();
        List<Outcome> outcomes = race(customers(12), user -> request(s, s.professionalId(), s.at(10, 0)));

        assertThat(booked(outcomes)).hasSize(1);
        assertThat(rejected(outcomes)).hasSize(11).containsOnly("SLOT_UNAVAILABLE");
        assertConsistent(s, 1);
    }

    @Test
    void overlappingButDifferentStartTimes() throws Exception {
        Scenario s = bookableBusiness();
        List<AuthUser> users = customers(8);
        List<Outcome> outcomes = race(users, user -> request(s, s.professionalId(),
                users.indexOf(user) % 2 == 0 ? s.at(10, 0) : s.at(10, 30))); // 10:00–11:00 x 10:30–11:30

        assertThat(booked(outcomes)).hasSize(1);
        assertConsistent(s, 1);
    }

    @Test
    void firstAvailableDistributesWithoutDoubleBooking() throws Exception {
        Scenario s = bookableBusiness();
        String bia = addProfessional(s, "Bia Concorrente");
        List<Outcome> outcomes = race(customers(6), user -> request(s, null, s.at(10, 0)));

        List<Booked> won = booked(outcomes);
        assertThat(won).hasSize(2);
        assertThat(won.stream().map(Booked::professionalId).map(UUID::toString))
                .containsExactlyInAnyOrder(s.professionalId(), bia);
        assertConsistent(s, 2);
    }

    @Test
    void sameIdempotencyKeyConcurrentlyCreatesExactlyOne() throws Exception {
        Scenario s = bookableBusiness();
        AuthUser user = customers(1).getFirst();
        BookingRequest req = request(s, s.professionalId(), s.at(10, 0));
        String key = "same-key-" + UUID.randomUUID();

        List<Outcome> outcomes = race(List.of(user, user, user, user, user), u -> req, key);

        assertThat(booked(outcomes)).hasSize(5);
        assertThat(booked(outcomes).stream().map(Booked::appointmentId).distinct()).hasSize(1);
        assertConsistent(s, 1);
    }

    // ------------------------------------------------------------- helpers

    private BookingRequest request(Scenario s, String professionalId, String startsAt) {
        return new BookingRequest(UUID.fromString(s.businessId()), UUID.fromString(s.serviceId()),
                professionalId == null ? null : UUID.fromString(professionalId), OffsetDateTime.parse(startsAt), null);
    }

    private List<AuthUser> customers(int n) {
        List<AuthUser> users = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            String email = uniqueEmail();
            WebClient web = registeredAndLoggedIn(email);
            UUID id = UUID.fromString(assertStatus(web.get("/api/v1/me"), 200).json().path("id").asText());
            users.add(new AuthUser(id, email, UUID.randomUUID()));
        }
        return users;
    }

    private List<Outcome> race(List<AuthUser> users, java.util.function.Function<AuthUser, BookingRequest> req) throws Exception {
        return race(users, req, null);
    }

    /** Dispara todas as reservas ao mesmo tempo. */
    private List<Outcome> race(List<AuthUser> users, java.util.function.Function<AuthUser, BookingRequest> req,
                               String sharedKey) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(users.size());
        CountDownLatch ready = new CountDownLatch(users.size());
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Outcome>> futures = new ArrayList<>();
        for (AuthUser user : users) {
            BookingRequest r = req.apply(user);
            String key = sharedKey != null ? sharedKey : "k-" + UUID.randomUUID();
            Callable<Outcome> task = () -> {
                ready.countDown();
                go.await();
                try {
                    var result = appointments.book(user, r, key, Source.WEB);
                    return new Booked(result.appointment().id(), result.appointment().professional().id());
                } catch (ApiException e) {
                    return new Rejected(e.code());
                }
            };
            futures.add(pool.submit(task));
        }
        ready.await(10, TimeUnit.SECONDS);
        go.countDown();
        List<Outcome> outcomes = new ArrayList<>();
        for (Future<Outcome> f : futures) {
            outcomes.add(f.get(30, TimeUnit.SECONDS));
        }
        pool.shutdown();
        return outcomes;
    }

    private static List<Booked> booked(List<Outcome> outcomes) {
        return outcomes.stream().filter(Booked.class::isInstance).map(Booked.class::cast).toList();
    }

    private static List<String> rejected(List<Outcome> outcomes) {
        return outcomes.stream().filter(Rejected.class::isInstance).map(o -> ((Rejected) o).code()).toList();
    }

    /** O banco permanece consistente: quantidade esperada e NENHUM par de reservas sobreposto. */
    private void assertConsistent(Scenario s, int expectedRows) {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM appointments WHERE business_id = ?::uuid AND status <> 'CANCELLED'",
                Integer.class, s.businessId())).isEqualTo(expectedRows);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM appointments a JOIN appointments b
                  ON a.professional_id = b.professional_id AND a.id < b.id
                 AND a.status <> 'CANCELLED' AND b.status <> 'CANCELLED'
                 AND tstzrange(a.starts_at, a.occupied_until) && tstzrange(b.starts_at, b.occupied_until)
                 WHERE a.business_id = ?::uuid""", Integer.class, s.businessId())).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM appointment_history WHERE business_id = ?::uuid AND action = 'CREATED'",
                Integer.class, s.businessId())).isEqualTo(expectedRows);
    }
}
