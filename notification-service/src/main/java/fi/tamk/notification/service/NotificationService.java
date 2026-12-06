package fi.tamk.notification.service;

import fi.tamk.notification.event.ReservationCreatedEvent;
import fi.tamk.notification.model.EmailNotification;
import fi.tamk.notification.model.NotificationStatus;
import fi.tamk.notification.repository.EmailNotificationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mail.MailException;
import org.springframework.mail.MailParseException;
import org.springframework.mail.MailPreparationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Handles ReservationCreated events:
 * 1. Ignores events whose eventId has already been received (duplicates).
 * 2. Saves the event to the database before sending (so it is never lost).
 * 3. Sends the confirmation email.
 * 4. If sending fails, schedules a retry with a growing delay,
 *    and gives up after max-attempts.
 */
@Service
public class NotificationService {

    public enum Outcome { SENT, RETRY_SCHEDULED, FAILED, DUPLICATE }

    private static final Logger log =
            LoggerFactory.getLogger(NotificationService.class);

    private final EmailNotificationRepository repository;
    private final ConfirmationEmailSender emailSender;
    private final int maxAttempts;
    private final Duration retryDelay;

    public NotificationService(
            EmailNotificationRepository repository,
            ConfirmationEmailSender emailSender,
            @Value("${app.notification.max-attempts:5}") int maxAttempts,
            @Value("${app.notification.retry-delay:30s}") Duration retryDelay) {
        this.repository = repository;
        this.emailSender = emailSender;
        this.maxAttempts = maxAttempts;
        this.retryDelay = retryDelay;
    }

    public Outcome handle(ReservationCreatedEvent event) {
        if (repository.existsById(event.eventId())) {
            log.info("Duplicate event {} ignored (already received)", event.eventId());
            return Outcome.DUPLICATE;
        }

        EmailNotification notification = EmailNotification.fromEvent(event);
        try {
            // persist (not merge): a second insert of the same eventId fails
            notification = repository.saveAndFlush(notification);
        } catch (DataIntegrityViolationException alreadyStored) {
            log.info("Duplicate event {} ignored (stored concurrently)", event.eventId());
            return Outcome.DUPLICATE;
        }

        log.info("Received reservation event {} for reservation {}",
                event.eventId(), event.reservationId());
        return deliver(notification);
    }

    /** Every few seconds, retry emails whose retry time has come. */
    @Scheduled(fixedDelayString = "${app.notification.retry-check-interval:10s}",
               initialDelayString = "${app.notification.retry-check-interval:10s}")
    public void retryFailedEmails() {
        List<EmailNotification> due = repository
                .findTop20ByStatusAndNextAttemptAtLessThanEqualOrderByNextAttemptAtAsc(
                        NotificationStatus.RETRY_SCHEDULED, Instant.now());

        for (EmailNotification notification : due) {
            log.info("Retrying email for event {} (attempt {} of {})",
                    notification.getEventId(),
                    notification.getAttempts() + 1, maxAttempts);
            deliver(notification);
        }
    }

    private Outcome deliver(EmailNotification notification) {
        Outcome outcome;
        try {
            emailSender.send(notification);
            notification.markSent();
            outcome = Outcome.SENT;
            log.info("Confirmation email sent to {} for event {}",
                    notification.getRecipient(), notification.getEventId());

        } catch (MailParseException | MailPreparationException permanent) {
            // e.g. an invalid email address: retrying would not help
            notification.markFailed(permanent.getMessage());
            outcome = Outcome.FAILED;
            log.error("Email for event {} failed permanently: {}",
                    notification.getEventId(), permanent.getMessage());

        } catch (MailException temporary) {
            // e.g. email service unreachable or wrong credentials
            int attemptNumber = notification.getAttempts() + 1;
            if (attemptNumber >= maxAttempts) {
                notification.markFailed(temporary.getMessage());
                outcome = Outcome.FAILED;
                log.error("Email for event {} failed after {} attempts: {}",
                        notification.getEventId(), attemptNumber, temporary.getMessage());
            } else {
                Instant next = Instant.now().plus(backoff(attemptNumber));
                notification.markRetry(temporary.getMessage(), next);
                outcome = Outcome.RETRY_SCHEDULED;
                log.warn("Email for event {} failed (attempt {}), retry at {}: {}",
                        notification.getEventId(), attemptNumber, next, temporary.getMessage());
            }
        }
        repository.save(notification);
        return outcome;
    }

    /** 1st retry after retryDelay, then 2x, 4x, 8x ... */
    Duration backoff(int attemptNumber) {
        return retryDelay.multipliedBy(1L << Math.min(attemptNumber - 1, 10));
    }
}
