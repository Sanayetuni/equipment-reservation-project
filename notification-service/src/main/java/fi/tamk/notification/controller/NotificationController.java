package fi.tamk.notification.controller;

import fi.tamk.notification.model.EmailNotification;
import fi.tamk.notification.repository.EmailNotificationRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Read-only view of received events and email status, useful in the demo. */
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final EmailNotificationRepository repository;

    public NotificationController(EmailNotificationRepository repository) {
        this.repository = repository;
    }

    @GetMapping
    public List<EmailNotification> list() {
        return repository.findAllByOrderByReceivedAtDesc();
    }
}
