package com.agendai.support;

import java.nio.file.Path;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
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
@ActiveProfiles("test")
public abstract class PostgresIntegrationTest {

    protected static final String MIGRATOR = "agendai_migrator";
    protected static final String MIGRATOR_PW = "migrator-test-pw";
    protected static final String APP = "agendai_app";
    protected static final String APP_PW = "app-test-pw";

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
}
