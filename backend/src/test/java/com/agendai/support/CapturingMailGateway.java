package com.agendai.support;

import static org.awaitility.Awaitility.await;

import com.agendai.common.mail.MailGateway;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Captura os e-mails em memória nos testes (o envio real é assíncrono). */
public class CapturingMailGateway implements MailGateway {

    public record Mail(String to, String subject, String body) {}

    private static final Pattern TOKEN = Pattern.compile("#token=([A-Za-z0-9_-]{43})");

    private final List<Mail> sent = new CopyOnWriteArrayList<>();

    @Override
    public void send(String to, String subject, String body) {
        sent.add(new Mail(to, subject, body));
    }

    public List<Mail> sentTo(String to) {
        return sent.stream().filter(m -> m.to().equalsIgnoreCase(to)).toList();
    }

    /** Aguarda um e-mail para "to" cujo assunto contém "subjectPart". */
    public Mail awaitMail(String to, String subjectPart) {
        return await().atMost(Duration.ofSeconds(10)).until(
                () -> sentTo(to).stream().filter(m -> m.subject().contains(subjectPart)).reduce((a, b) -> b),
                Optional::isPresent).orElseThrow();
    }

    public String awaitToken(String to, String subjectPart) {
        Matcher m = TOKEN.matcher(awaitMail(to, subjectPart).body());
        if (!m.find()) {
            throw new AssertionError("E-mail sem token");
        }
        return m.group(1);
    }
}
