package com.agendai.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.agendai.support.PostgresIntegrationTest;
import com.agendai.support.WebClient;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * Ataques contra o JWT. Parte de uma sessão REAL válida (usuário e sid
 * existentes), alterando apenas um aspecto por vez: assim cada teste prova
 * que é a validação específica que rejeita o token.
 */
class JwtValidationIT extends PostgresIntegrationTest {

    @Autowired
    SecretKey realKey;

    WebClient web;
    String userId;
    String sessionId;

    @BeforeEach
    void login() {
        web = registeredAndLoggedIn(uniqueEmail());
        userId = assertStatus(web.get("/api/v1/me"), 200).json().path("id").asText();
        sessionId = assertStatus(web.get("/api/v1/me/sessions"), 200).json().get(0).path("id").asText();
    }

    @Test
    void controlTokenSignedCorrectlyIsAccepted() {
        assertThat(callWith(sign(realKey, "agendai-api", "agendai-web", Instant.now().plusSeconds(300), sessionId))).isEqualTo(200);
    }

    @Test
    void rejectsTamperedSignature() {
        String token = web.cookie("agendai_at");
        String[] parts = token.split("\\.");
        String payload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
        String forged = Base64.getUrlEncoder().withoutPadding().encodeToString(
                payload.replace(userId, UUID.randomUUID().toString()).getBytes(StandardCharsets.UTF_8));
        assertThat(callWith(parts[0] + "." + forged + "." + parts[2])).isEqualTo(401);
    }

    @Test
    void rejectsAlgNone() {
        String header = b64("{\"alg\":\"none\",\"typ\":\"JWT\"}");
        String payload = b64("{\"iss\":\"agendai-api\",\"aud\":[\"agendai-web\"],\"sub\":\"" + userId
                + "\",\"sid\":\"" + sessionId + "\",\"exp\":" + (Instant.now().getEpochSecond() + 300) + "}");
        assertThat(callWith(header + "." + payload + ".")).isEqualTo(401);
    }

    @Test
    void rejectsWrongKey() {
        SecretKey attackerKey = new SecretKeySpec("chave-do-atacante-com-32-bytes-ou-mais!!".getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        assertThat(callWith(sign(attackerKey, "agendai-api", "agendai-web", Instant.now().plusSeconds(300), sessionId))).isEqualTo(401);
    }

    @Test
    void rejectsWrongIssuer() {
        assertThat(callWith(sign(realKey, "outro-emissor", "agendai-web", Instant.now().plusSeconds(300), sessionId))).isEqualTo(401);
    }

    @Test
    void rejectsWrongAudience() {
        assertThat(callWith(sign(realKey, "agendai-api", "outra-aplicacao", Instant.now().plusSeconds(300), sessionId))).isEqualTo(401);
    }

    @Test
    void rejectsExpiredToken() {
        assertThat(callWith(sign(realKey, "agendai-api", "agendai-web", Instant.now().minusSeconds(120), sessionId))).isEqualTo(401);
    }

    @Test
    void rejectsUnknownSession() {
        assertThat(callWith(sign(realKey, "agendai-api", "agendai-web", Instant.now().plusSeconds(300), UUID.randomUUID().toString())))
                .isEqualTo(401);
    }

    @Test
    void ignoresAuthorizationHeaderTokens() throws Exception {
        String valid = sign(realKey, "agendai-api", "agendai-web", Instant.now().plusSeconds(300), sessionId);
        int status = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/me")
                .header("Authorization", "Bearer " + valid)).andReturn().getResponse().getStatus();
        assertThat(status).isEqualTo(401);
    }

    private int callWith(String token) {
        WebClient client = browser();
        client.setCookie("agendai_at", token);
        return client.get("/api/v1/me").status();
    }

    private String sign(SecretKey key, String issuer, String audience, Instant expiresAt, String sid) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .audience(List.of(audience))
                .subject(userId)
                .issuedAt(expiresAt.minusSeconds(900))
                .expiresAt(expiresAt)
                .claim("sid", sid)
                .build();
        return new NimbusJwtEncoder(new ImmutableSecret<>(key))
                .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    private static String b64(String json) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(StandardCharsets.UTF_8));
    }
}
