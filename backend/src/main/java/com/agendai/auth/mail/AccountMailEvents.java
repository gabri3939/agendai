package com.agendai.auth.mail;

/**
 * Eventos que geram e-mails. São publicados dentro da transação e enviados
 * somente APÓS o commit, de forma assíncrona: o tempo de resposta da API não
 * depende do SMTP (evitando enumeração de contas por tempo de resposta).
 */
public final class AccountMailEvents {

    private AccountMailEvents() {}

    public record VerificationRequested(String email, String name, String rawToken) {}

    /** Alguém tentou cadastrar um e-mail que já tem conta. */
    public record ExistingAccountRegistration(String email, String name) {}

    public record PasswordResetRequested(String email, String name, String rawToken) {}

    public record PasswordChanged(String email, String name) {}
}
