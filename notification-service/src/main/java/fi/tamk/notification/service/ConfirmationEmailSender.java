package fi.tamk.notification.service;

import fi.tamk.notification.model.EmailNotification;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

import java.time.format.DateTimeFormatter;

/**
 * Talks to the external email service over SMTP.
 * Host, port and credentials come from environment variables
 * (see application.properties), so the same code works with
 * Mailtrap, Gmail, Brevo or any other SMTP provider.
 */
@Component
public class ConfirmationEmailSender {

    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("d.M.yyyy");

    private final JavaMailSender mailSender;
    private final String fromAddress;

    public ConfirmationEmailSender(
            JavaMailSender mailSender,
            @Value("${app.mail.from}") String fromAddress) {
        this.mailSender = mailSender;
        this.fromAddress = fromAddress;
    }

    /** Sends the confirmation email. Throws MailException if the email service rejects it. */
    public void send(EmailNotification notification) throws MailException {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(fromAddress);
        message.setTo(notification.getRecipient());
        message.setSubject("Reservation confirmed: " + notification.getEquipmentName());
        message.setText(buildBody(notification));
        mailSender.send(message);
    }

    String buildBody(EmailNotification n) {
        return """
                Hello,

                Your equipment reservation has been confirmed.

                Reservation ID: %d
                Equipment:      %s
                From:           %s
                To:             %s (included)

                Please return the equipment on time.

                Equipment Reservation Service

                (event %s)
                """.formatted(
                n.getReservationId(),
                n.getEquipmentName(),
                n.getStartDate().format(DATE),
                n.getEndDate().format(DATE),
                n.getEventId());
    }
}
