package sn.mbotaay.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import sn.mbotaay.service.Exceptions.BusinessRuleException;

/** Envoi d'e-mails par SMTP. Désactivé par défaut (MAIL_ENABLED=false) : l'application fonctionne sans. */
@Service
public class MailService {

    private static final Logger log = LoggerFactory.getLogger(MailService.class);

    private final ObjectProvider<JavaMailSender> sender;
    private final boolean enabled;
    private final String from;

    public MailService(ObjectProvider<JavaMailSender> sender,
                       @Value("${app.mail.enabled:false}") boolean enabled,
                       @Value("${app.mail.from:no-reply@mbotaay.sn}") String from) {
        this.sender = sender;
        this.enabled = enabled;
        this.from = from;
    }

    public boolean enabled() {
        return enabled && sender.getIfAvailable() != null;
    }

    /** @throws BusinessRuleException si l'envoi est désactivé ou échoue (le détail technique reste dans les journaux) */
    public void send(String to, String subject, String body) {
        JavaMailSender s = sender.getIfAvailable();
        if (!enabled || s == null) {
            throw new BusinessRuleException("L'envoi d'e-mails n'est pas configuré sur ce serveur.");
        }
        SimpleMailMessage m = new SimpleMailMessage();
        m.setFrom(from);
        m.setTo(to);
        m.setSubject(subject);
        m.setText(body);
        try {
            s.send(m);
        } catch (MailException e) {
            log.error("Échec d'envoi d'e-mail : {}", e.getMessage());
            throw new BusinessRuleException("L'e-mail n'a pas pu être envoyé. Vérifiez l'adresse et la configuration du serveur de messagerie.");
        }
    }
}
