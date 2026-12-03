package com.agendai.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Habilita @Async (envio de e-mails) e @Scheduled (limpeza de tokens expirados). */
@Configuration
@EnableAsync
@EnableScheduling
public class AsyncConfig {}
