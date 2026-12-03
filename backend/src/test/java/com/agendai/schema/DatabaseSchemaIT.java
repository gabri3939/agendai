package com.agendai.schema;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agendai.support.PostgresIntegrationTest;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * Verifica as garantias do BANCO (camada final de defesa), executando com o
 * usuário real da aplicação (agendai_app), e não com superusuário.
 */
class DatabaseSchemaIT extends PostgresIntegrationTest {

    /** Conexão da aplicação: privilégio mínimo. */
    @Autowired
    JdbcTemplate app;

    /** Conexão do dono do schema, usada apenas para limpar dados entre testes. */
    JdbcTemplate owner;

    static final OffsetDateTime T14 = OffsetDateTime.of(2030, 3, 4, 14, 0, 0, 0, ZoneOffset.ofHours(-3));

    UUID businessA;
    UUID businessB;
    UUID proA;
    UUID serviceA60;
    UUID serviceB;
    UUID customer;

    @BeforeEach
    void seed() {
        owner = new JdbcTemplate(new DriverManagerDataSource(jdbcUrl(), MIGRATOR, MIGRATOR_PW));
        owner.execute("""
            TRUNCATE appointment_history, appointments, schedule_blocks, professional_services,
                     professional_working_hours, services, professionals, business_working_hours,
                     business_settings, business_members, businesses, users CASCADE""");

        customer = insertUser("cliente@teste.com");
        businessA = insertBusiness("barbearia-a");
        businessB = insertBusiness("salao-b");
        proA = app.queryForObject(
            "INSERT INTO professionals (business_id, name) VALUES (?, 'Ana') RETURNING id", UUID.class, businessA);
        serviceA60 = insertService(businessA, "Corte", 60, 0);
        serviceB = insertService(businessB, "Escova", 30, 0);
    }

    @Nested
    @DisplayName("Restrição de exclusão de agendamentos")
    class Overlap {

        @Test
        @DisplayName("recusa agendamento que se sobrepõe ao intervalo completo de outro (14h–15h x 14h30)")
        void rejectsOverlap() {
            insertAppointment(serviceA60, T14, 60, 0, "CONFIRMED");

            assertThatThrownBy(() -> insertAppointment(serviceA60, T14.plusMinutes(30), 60, 0, "CONFIRMED"))
                .isInstanceOf(DataAccessException.class)
                .satisfies(ex -> assertThat(sqlState(ex)).isEqualTo("23P01"));
        }

        @Test
        @DisplayName("permite agendamento imediatamente após o fim (intervalo semiaberto [início, fim))")
        void allowsAdjacent() {
            insertAppointment(serviceA60, T14, 60, 0, "CONFIRMED");
            insertAppointment(serviceA60, T14.plusMinutes(60), 60, 0, "CONFIRMED");

            assertThat(countAppointments()).isEqualTo(2);
        }

        @Test
        @DisplayName("o buffer do serviço também é considerado ocupado")
        void bufferCountsAsOccupied() {
            insertAppointment(serviceA60, T14, 60, 15, "CONFIRMED"); // ocupa 14:00–15:15

            assertThatThrownBy(() -> insertAppointment(serviceA60, T14.plusMinutes(60), 60, 0, "CONFIRMED"))
                .satisfies(ex -> assertThat(sqlState(ex)).isEqualTo("23P01"));
        }

        @Test
        @DisplayName("agendamento cancelado libera o horário")
        void cancelledFreesSlot() {
            UUID first = insertAppointment(serviceA60, T14, 60, 0, "CONFIRMED");
            app.update("UPDATE appointments SET status = 'CANCELLED', cancelled_at = now() WHERE id = ?", first);

            insertAppointment(serviceA60, T14, 60, 0, "CONFIRMED");
            assertThat(countAppointments()).isEqualTo(2);
        }

        @Test
        @DisplayName("duração gravada precisa ser coerente com início e fim")
        void rejectsTamperedDuration() {
            assertThatThrownBy(() -> app.update("""
                    INSERT INTO appointments (business_id, professional_id, service_id, customer_id,
                        starts_at, ends_at, occupied_until, service_name, price_cents, duration_minutes, buffer_minutes)
                    VALUES (?, ?, ?, ?, ?, ?, ?, 'Corte', 5000, 60, 0)""",
                    businessA, proA, serviceA60, customer, T14, T14.plusMinutes(10), T14.plusMinutes(10)))
                .satisfies(ex -> assertThat(sqlState(ex)).isEqualTo("23514")); // check_violation
        }
    }

    @Nested
    @DisplayName("Isolamento entre negócios no banco")
    class TenantIsolation {

        @Test
        @DisplayName("não vincula serviço de outro negócio a um profissional")
        void rejectsCrossTenantProfessionalService() {
            assertThatThrownBy(() -> app.update(
                    "INSERT INTO professional_services (business_id, professional_id, service_id) VALUES (?, ?, ?)",
                    businessA, proA, serviceB))
                .satisfies(ex -> assertThat(sqlState(ex)).isEqualTo("23503")); // foreign_key_violation
        }

        @Test
        @DisplayName("não cria agendamento com profissional de um negócio e serviço de outro")
        void rejectsCrossTenantAppointment() {
            assertThatThrownBy(() -> insertAppointment(serviceB, T14, 30, 0, "CONFIRMED"))
                .satisfies(ex -> assertThat(sqlState(ex)).isEqualTo("23503"));
        }
    }

    @Nested
    @DisplayName("Privilégio mínimo do usuário da aplicação")
    class LeastPrivilege {

        @Test
        @DisplayName("não executa DDL")
        void cannotRunDdl() {
            assertThatThrownBy(() -> app.execute("CREATE TABLE intruso (id int)"))
                .satisfies(ex -> assertThat(sqlState(ex)).isEqualTo("42501")); // insufficient_privilege
            assertThatThrownBy(() -> app.execute("DROP TABLE appointments"))
                .satisfies(ex -> assertThat(sqlState(ex)).isEqualTo("42501"));
        }

        @Test
        @DisplayName("não apaga agendamentos (apenas cancela)")
        void cannotDeleteAppointments() {
            insertAppointment(serviceA60, T14, 60, 0, "CONFIRMED");
            assertThatThrownBy(() -> app.update("DELETE FROM appointments"))
                .satisfies(ex -> assertThat(sqlState(ex)).isEqualTo("42501"));
            assertThat(countAppointments()).isEqualTo(1);
        }

        @Test
        @DisplayName("histórico de agendamentos é somente inserção")
        void historyIsAppendOnly() {
            UUID appt = insertAppointment(serviceA60, T14, 60, 0, "CONFIRMED");
            app.update("INSERT INTO appointment_history (appointment_id, business_id, action, to_status) VALUES (?, ?, 'CREATED', 'CONFIRMED')",
                appt, businessA);

            assertThatThrownBy(() -> app.update("UPDATE appointment_history SET to_status = 'CANCELLED'"))
                .satisfies(ex -> assertThat(sqlState(ex)).isEqualTo("42501"));
            assertThatThrownBy(() -> app.update("DELETE FROM appointment_history"))
                .satisfies(ex -> assertThat(sqlState(ex)).isEqualTo("42501"));
        }

        @Test
        @DisplayName("não lê nem altera o histórico de migrations (regressão de VULN-01)")
        void cannotTouchMigrationHistory() {
            assertThatThrownBy(() -> app.queryForObject("SELECT count(*) FROM flyway_schema_history", Integer.class))
                .satisfies(ex -> assertThat(sqlState(ex)).isEqualTo("42501"));
            assertThatThrownBy(() -> app.update("DELETE FROM flyway_schema_history"))
                .satisfies(ex -> assertThat(sqlState(ex)).isEqualTo("42501"));
        }

        @Test
        @DisplayName("mensagens de contato não podem ser apagadas pela aplicação")
        void contactMessagesAreNotDeletable() {
            assertThatThrownBy(() -> app.update("DELETE FROM contact_messages"))
                .satisfies(ex -> assertThat(sqlState(ex)).isEqualTo("42501"));
        }

        @Test
        @DisplayName("a aplicação não conecta como superusuário")
        void appIsNotSuperuser() {
            Boolean superuser = app.queryForObject(
                "SELECT rolsuper FROM pg_roles WHERE rolname = current_user", Boolean.class);
            assertThat(superuser).isFalse();
        }
    }

    // ----------------------------------------------------------------- helpers

    private UUID insertUser(String email) {
        return app.queryForObject(
            "INSERT INTO users (email, password_hash, full_name) VALUES (?, 'x', 'Pessoa Teste') RETURNING id",
            UUID.class, email);
    }

    private UUID insertBusiness(String slug) {
        return app.queryForObject(
            "INSERT INTO businesses (slug, name, category) VALUES (?, ?, 'BARBERSHOP') RETURNING id",
            UUID.class, slug, "Negócio " + slug);
    }

    private UUID insertService(UUID business, String name, int duration, int buffer) {
        return app.queryForObject("""
            INSERT INTO services (business_id, name, price_cents, duration_minutes, buffer_minutes)
            VALUES (?, ?, 5000, ?, ?) RETURNING id""", UUID.class, business, name, duration, buffer);
    }

    private UUID insertAppointment(UUID service, OffsetDateTime start, int duration, int buffer, String status) {
        OffsetDateTime end = start.plusMinutes(duration);
        return app.queryForObject("""
            INSERT INTO appointments (business_id, professional_id, service_id, customer_id, starts_at, ends_at,
                occupied_until, service_name, price_cents, duration_minutes, buffer_minutes, status)
            VALUES (?, ?, ?, ?, ?, ?, ?, 'Serviço', 5000, ?, ?, ?) RETURNING id""",
            UUID.class, businessA, proA, service, customer, start, end, end.plusMinutes(buffer), duration, buffer, status);
    }

    private int countAppointments() {
        return app.queryForObject("SELECT count(*) FROM appointments", Integer.class);
    }

    private static String sqlState(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (t instanceof SQLException sql) {
                return sql.getSQLState();
            }
        }
        return null;
    }
}
