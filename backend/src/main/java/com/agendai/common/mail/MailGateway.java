package com.agendai.common.mail;

/** Porta de saída para envio de e-mails (permite trocar SMTP por outro provedor e capturar nos testes). */
public interface MailGateway {

    void send(String to, String subject, String body);
}
