package com.agendai.business.invitation;

import com.agendai.business.BusinessEnums.MemberRole;
import com.agendai.common.mail.MailGateway;
import com.agendai.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class InvitationMailer {

    private static final Logger log = LoggerFactory.getLogger(InvitationMailer.class);

    private final MailGateway mail;
    private final AppProperties props;

    public InvitationMailer(MailGateway mail, AppProperties props) {
        this.mail = mail;
        this.props = props;
    }

    @Async
    @TransactionalEventListener
    public void on(InvitationService.InvitationCreated e) {
        String role = e.role() == MemberRole.ADMIN ? "administrador(a)" : "profissional";
        try {
            mail.send(e.email(), "Convite para participar de " + e.businessName() + " no AgendAI", """
                Olá!

                Você foi convidado(a) para participar de "%s" no AgendAI como %s.

                Para aceitar, entre (ou crie sua conta) com ESTE e-mail e acesse o link abaixo (válido por 7 dias):

                %s/convite#token=%s

                Se você não esperava este convite, ignore este e-mail.
                """.formatted(e.businessName(), role, props.publicUrl(), e.rawToken()));
        } catch (RuntimeException ex) {
            log.error("Falha ao enviar convite: {}", ex.getClass().getSimpleName());
        }
    }
}
