package fi.tamk.notification.model;

public enum NotificationStatus {
    /** Event saved, email not sent yet. */
    PENDING,
    /** Confirmation email accepted by the email service. */
    SENT,
    /** Sending failed; the retry job will try again later. */
    RETRY_SCHEDULED,
    /** Sending failed permanently or the retry limit was reached. */
    FAILED
}
