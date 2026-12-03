package com.agendai.user;

import java.time.Instant;
import java.util.UUID;

public record SessionResponse(UUID id, Instant startedAt, Instant lastActivityAt, Instant expiresAt,
                              String userAgent, boolean current) {}
