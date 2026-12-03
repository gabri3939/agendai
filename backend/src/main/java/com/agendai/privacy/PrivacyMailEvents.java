package com.agendai.privacy;

/** Eventos publicados na transação; os e-mails saem só depois do commit. */
public final class PrivacyMailEvents {

    private PrivacyMailEvents() {}

    public record AccountDeleted(String email, String name) {}

    public record ContactReceived(String protocol, String name, String email, String subject, String message,
                                  boolean authenticated) {}
}
