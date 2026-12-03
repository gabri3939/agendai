package com.agendai.auth.mail;

import com.agendai.common.mail.MailGateway;
import com.agendai.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Envia os e-mails de conta. Os links levam o token no FRAGMENTO da URL (#),
 * que o navegador não envia a servidores nem a terceiros via Referer, e que
 * não aparece em logs de acesso.
 */
@Component
public class AccountMailer {

    private static final Logger log = LoggerFactory.getLogger(AccountMailer.class);

    private final MailGateway mail;
    private final AppProperties props;

    public AccountMailer(MailGateway mail, AppProperties props) {
        this.mail = mail;
        this.props = props;
    }

    @Async
    @TransactionalEventListener
    public void on(AccountMailEvents.VerificationRequested e) {
        send(e.email(), "Confirme seu e-mail no AgendAI", """
            Olá, %s!

            Para ativar sua conta no AgendAI, acesse o link abaixo (válido por 24 horas):

            %s/verificar-email#token=%s

            Se você não criou esta conta, ignore este e-mail.
            """.formatted(e.name(), props.publicUrl(), e.rawToken()));
    }

    @Async
    @TransactionalEventListener
    public void on(AccountMailEvents.ExistingAccountRegistration e) {
        send(e.email(), "Tentativa de cadastro no AgendAI", """
            Olá, %s!

            Recebemos um pedido de cadastro com este e-mail, mas você já possui uma conta.
            Se foi você e esqueceu a senha, use a opção "Esqueci minha senha":

            %s/esqueci-senha

            Se não foi você, nenhuma ação é necessária.
            """.formatted(e.name(), props.publicUrl()));
    }

    @Async
    @TransactionalEventListener
    public void on(AccountMailEvents.PasswordResetRequested e) {
        send(e.email(), "Redefinição de senha do AgendAI", """
            Olá, %s!

            Para redefinir sua senha, acesse o link abaixo (válido por 30 minutos e utilizável uma única vez):

            %s/redefinir-senha#token=%s

            Se você não pediu a redefinição, ignore este e-mail. Sua senha atual continua válida.
            """.formatted(e.name(), props.publicUrl(), e.rawToken()));
    }

    @Async
    @TransactionalEventListener
    public void on(AccountMailEvents.PasswordChanged e) {
        send(e.email(), "Sua senha do AgendAI foi alterada", """
            Olá, %s!

            A senha da sua conta acabou de ser alterada e as outras sessões foram encerradas.
            Se não foi você, redefina sua senha imediatamente:

            %s/esqueci-senha
            """.formatted(e.name(), props.publicUrl()));
    }

    private void send(String to, String subject, String body) {
        try {
            mail.send(to, subject, body);
        } catch (RuntimeException ex) {
            // Nunca registrar o corpo (contém token).
            log.error("Falha ao enviar e-mail '{}': {}", subject, ex.getClass().getSimpleName());
        }
    }
}
