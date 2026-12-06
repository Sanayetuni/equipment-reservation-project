package fi.tamk.notification.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import fi.tamk.notification.event.ReservationCreatedEvent;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.springframework.data.domain.Persistable;

import java.time.Instant;
import java.time.LocalDate;

/**
 * One row per received event. The eventId is the primary key,
 * so the same event can never be stored (or emailed) twice.
 * The row also keeps the data needed to retry a failed email
 * without receiving the event again.
 */
@Entity
@Table(name = "email_notification")
public class EmailNotification implements Persistable<String> {

    @Id
    @Column(length = 100)
    private String eventId;

    private Long reservationId;
    private Long equipmentId;
    private String equipmentName;

    @Column(nullable = false)
    private String recipient;

    private LocalDate startDate;
    private LocalDate endDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private NotificationStatus status;

    private int attempts;

    @Column(length = 1000)
    private String lastError;

    private Instant receivedAt;
    private Instant nextAttemptAt;
    private Instant sentAt;

    /** True until first saved, so Spring Data inserts instead of updating. */
    @Transient
    private boolean isNew = true;

    protected EmailNotification() {
        // for JPA
    }

    public static EmailNotification fromEvent(ReservationCreatedEvent event) {
        EmailNotification n = new EmailNotification();
        n.eventId = event.eventId();
        n.reservationId = event.reservationId();
        n.equipmentId = event.equipmentId();
        n.equipmentName = event.equipmentName();
        n.recipient = event.studentEmail();
        n.startDate = event.startDate();
        n.endDate = event.endDate();
        n.status = NotificationStatus.PENDING;
        n.receivedAt = Instant.now();
        return n;
    }

    public void markSent() {
        attempts++;
        status = NotificationStatus.SENT;
        sentAt = Instant.now();
        nextAttemptAt = null;
        lastError = null;
    }

    public void markRetry(String error, Instant nextAttempt) {
        attempts++;
        status = NotificationStatus.RETRY_SCHEDULED;
        lastError = truncate(error);
        nextAttemptAt = nextAttempt;
    }

    public void markFailed(String error) {
        attempts++;
        status = NotificationStatus.FAILED;
        lastError = truncate(error);
        nextAttemptAt = null;
    }

    private static String truncate(String text) {
        if (text == null) {
            return null;
        }
        return text.length() <= 1000 ? text : text.substring(0, 1000);
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        isNew = false;
    }

    @Override
    @JsonIgnore
    public String getId() { return eventId; }

    @Override
    @JsonIgnore
    public boolean isNew() { return isNew; }

    public String getEventId() { return eventId; }
    public Long getReservationId() { return reservationId; }
    public Long getEquipmentId() { return equipmentId; }
    public String getEquipmentName() { return equipmentName; }
    public String getRecipient() { return recipient; }
    public LocalDate getStartDate() { return startDate; }
    public LocalDate getEndDate() { return endDate; }
    public NotificationStatus getStatus() { return status; }
    public int getAttempts() { return attempts; }
    public String getLastError() { return lastError; }
    public Instant getReceivedAt() { return receivedAt; }
    public Instant getNextAttemptAt() { return nextAttemptAt; }
    public Instant getSentAt() { return sentAt; }
}
