package com.agendai.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/**
 * Base para testes de integração contra PostgreSQL REAL (não H2): restrições
 * de exclusão, btree_gist e privilégios só podem ser verificados no Postgres.
 *
 * O container é inicializado com o MESMO script de papéis usado no
 * docker-compose, então os testes rodam com o usuário de privilégio mínimo.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestMailConfig.class)
public abstract class PostgresIntegrationTest {

    protected static final String MIGRATOR = "agendai_migrator";
    protected static final String MIGRATOR_PW = "migrator-test-pw";
    protected static final String APP = "agendai_app";
    protected static final String APP_PW = "app-test-pw";

    /** Senha válida pela política, usada nos testes. */
    protected static final String STRONG_PASSWORD = "Correta-Cavalo-Bateria-42";

    protected static final PostgreSQLContainer<?> POSTGRES =
        new PostgreSQLContainer<>("postgres:16.10-alpine")
            .withDatabaseName("agendai")
            .withUsername("postgres")
            .withPassword("superuser-test-pw")
            .withEnv("DB_MIGRATOR_USER", MIGRATOR)
            .withEnv("DB_MIGRATOR_PASSWORD", MIGRATOR_PW)
            .withEnv("DB_APP_USER", APP)
            .withEnv("DB_APP_PASSWORD", APP_PW)
            .withCopyFileToContainer(
                MountableFile.forHostPath(Path.of("..", "infra", "postgres", "init", "01-roles.sh"), 0755),
                "/docker-entrypoint-initdb.d/01-roles.sh");

    static {
        // Um único container para toda a suíte (inicialização mais rápida).
        POSTGRES.start();
    }

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected ObjectMapper mapper;

    @Autowired
    protected CapturingMailGateway mail;

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        String url = POSTGRES.getJdbcUrl() + "&currentSchema=agendai";
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", () -> APP);
        registry.add("spring.datasource.password", () -> APP_PW);
        registry.add("spring.flyway.url", () -> url);
        registry.add("spring.flyway.user", () -> MIGRATOR);
        registry.add("spring.flyway.password", () -> MIGRATOR_PW);
        registry.add("spring.flyway.placeholders.appRole", () -> APP);
    }

    protected static String jdbcUrl() {
        return POSTGRES.getJdbcUrl() + "&currentSchema=agendai";
    }

    protected WebClient browser() {
        return new WebClient(mvc, mapper).init();
    }

    protected static String uniqueEmail() {
        return "u" + UUID.randomUUID().toString().substring(0, 12) + "@teste.com";
    }

    /** Cadastra, confirma o e-mail e faz login. Retorna o navegador já autenticado. */
    protected WebClient registeredAndLoggedIn(String email) {
        WebClient web = browser();
        register(web, email, STRONG_PASSWORD);
        String token = mail.awaitToken(email, "Confirme");
        assertStatus(web.post("/api/v1/auth/verify-email", Map.of("token", token)), 204);
        assertStatus(web.post("/api/v1/auth/login", Map.of("email", email, "password", STRONG_PASSWORD)), 200);
        return web;
    }

    protected void register(WebClient web, String email, String password) {
        assertStatus(web.post("/api/v1/auth/register",
                Map.of("email", email, "password", password, "fullName", "Maria Teste")), 202);
    }

    protected static WebClient.Response assertStatus(WebClient.Response res, int expected) {
        if (res.status() != expected) {
            throw new AssertionError("Esperado HTTP " + expected + ", recebido " + res.status() + ": " + res.body());
        }
        return res;
    }
}
