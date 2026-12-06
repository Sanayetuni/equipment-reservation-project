package fi.tamk.notification.repository;

import fi.tamk.notification.model.EmailNotification;
import fi.tamk.notification.model.NotificationStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

public interface EmailNotificationRepository
        extends JpaRepository<EmailNotification, String> {

    List<EmailNotification> findTop20ByStatusAndNextAttemptAtLessThanEqualOrderByNextAttemptAtAsc(
            NotificationStatus status, Instant now);

    List<EmailNotification> findAllByOrderByReceivedAtDesc();
}
