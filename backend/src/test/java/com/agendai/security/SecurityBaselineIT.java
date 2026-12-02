package com.agendai.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.agendai.support.PostgresIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class SecurityBaselineIT extends PostgresIntegrationTest {

    @Autowired
    TestRestTemplate http;

    @Test
    void healthIsPublicAndRevealsNoDetails() {
        ResponseEntity<String> res = http.getForEntity("/actuator/health", String.class);

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(res.getBody()).isEqualTo("{\"status\":\"UP\"}");
    }

    @Test
    void anyOtherEndpointRequiresAuthentication() {
        assertThat(http.getForEntity("/api/v1/anything", String.class).getStatusCode())
            .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(http.getForEntity("/actuator/env", String.class).getStatusCode())
            .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void securityHeadersArePresent() {
        HttpHeaders h = http.getForEntity("/actuator/health", String.class).getHeaders();

        assertThat(h.getFirst("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(h.getFirst("X-Frame-Options")).isEqualTo("DENY");
        assertThat(h.getFirst("Referrer-Policy")).isEqualTo("no-referrer");
        assertThat(h.getFirst("Content-Security-Policy")).contains("frame-ancestors 'none'");
    }

    @Test
    void corsRejectsUnknownOrigin() {
        HttpHeaders headers = new HttpHeaders();
        headers.setOrigin("https://site-malicioso.example");
        headers.setAccessControlRequestMethod(HttpMethod.POST);

        ResponseEntity<String> res = http.exchange("/api/v1/appointments", HttpMethod.OPTIONS,
            new HttpEntity<>(headers), String.class);

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(res.getHeaders().getAccessControlAllowOrigin()).isNull();
    }

    @Test
    void corsAllowsConfiguredOrigin() {
        HttpHeaders headers = new HttpHeaders();
        headers.setOrigin("http://localhost:5173");
        headers.setAccessControlRequestMethod(HttpMethod.POST);

        ResponseEntity<String> res = http.exchange("/api/v1/appointments", HttpMethod.OPTIONS,
            new HttpEntity<>(headers), String.class);

        assertThat(res.getHeaders().getAccessControlAllowOrigin()).isEqualTo("http://localhost:5173");
    }
}
