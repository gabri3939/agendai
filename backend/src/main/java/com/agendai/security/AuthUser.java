package com.agendai.security;

import java.util.UUID;

/**
 * Identidade autenticada, derivada EXCLUSIVAMENTE do token validado no servidor.
 * Nunca use ids de usuário vindos do corpo/URL da requisição para decidir identidade.
 */
public record AuthUser(UUID id, String email, UUID sessionId) {}
