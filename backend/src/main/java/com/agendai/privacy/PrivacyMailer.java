package com.agendai.privacy;

import com.agendai.common.mail.MailGateway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * E-mails de privacidade e contato. A mensagem de contato vai SOMENTE para a
 * caixa do AgendAI: o formulário nunca envia e-mail para o endereço digitado,
 * o que impediria usá-lo para mandar mensagens a terceiros.
 */
@Component
public class PrivacyMailer {

    private static final Logger log = LoggerFactory.getLogger(PrivacyMailer.class);

    private final MailGateway mail;
    private final PrivacyProperties props;

    public PrivacyMailer(MailGateway mail, PrivacyProperties props) {
        this.mail = mail;
        this.props = props;
    }

    @Async
    @TransactionalEventListener
    public void on(PrivacyMailEvents.AccountDeleted e) {
        send(e.email(), "Sua conta no AgendAI foi excluída", """
            Olá, %s!

            Sua conta no AgendAI foi excluída, conforme solicitado.

            Removemos seu nome, e-mail, telefone, senha, sessões e conversas com o assistente.
            Agendamentos futuros foram cancelados. Os registros de atendimentos já realizados
            continuam com os estabelecimentos, sem identificar você.

            Se você não pediu a exclusão, responda pelo canal de contato do AgendAI.
            """.formatted(e.name()));
    }

    @Async
    @TransactionalEventListener
    public void on(PrivacyMailEvents.ContactReceived e) {
        send(props.contactEmail(), "[Contato " + e.protocol() + "] " + e.subject(), """
            Nova mensagem recebida pelo canal de contato.

            Protocolo: %s
            Assunto: %s
            Nome: %s
            E-mail informado: %s
            Enviada por usuário autenticado: %s

            Mensagem:
            %s
            """.formatted(e.protocol(), e.subject(), e.name(), e.email(), e.authenticated() ? "sim" : "não", e.message()));
    }

    private void send(String to, String subject, String body) {
        try {
            mail.send(to, subject, body);
        } catch (RuntimeException ex) {
            log.warn("Falha ao enviar e-mail de privacidade/contato: {}", ex.getClass().getSimpleName());
        }
    }
}
