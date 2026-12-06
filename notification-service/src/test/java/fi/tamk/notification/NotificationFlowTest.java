package fi.tamk.notification;

import com.icegreen.greenmail.configuration.GreenMailConfiguration;
import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.ServerSetupTest;
import fi.tamk.notification.model.EmailNotification;
import fi.tamk.notification.model.NotificationStatus;
import fi.tamk.notification.repository.EmailNotificationRepository;
import fi.tamk.notification.service.ConfirmationEmailSender;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jms.core.JmsTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

/**
 * End-to-end test of the notification application:
 * JSON text message on the queue -> stored event -> email.
 * Runs with an embedded Artemis broker, H2 and a fake SMTP server,
 * so it needs no VPN or passwords.
 */
@SpringBootTest
@ActiveProfiles("test")
class NotificationFlowTest {

    @RegisterExtension
    static GreenMailExtension smtp = new GreenMailExtension(ServerSetupTest.SMTP)
            .withConfiguration(GreenMailConfiguration.aConfig()
                    .withUser("test-user", "test-password"));

    @Autowired
    JmsTemplate jmsTemplate;

    @Autowired
    EmailNotificationRepository repository;

    @MockitoSpyBean
    ConfirmationEmailSender emailSender;

    @Value("${app.reservation-queue}")
    String queue;

    @BeforeEach
    void clean() {
        repository.deleteAll();
        reset(emailSender);
    }

    @Test
    void reservationEventResultsInConfirmationEmail() throws Exception {
        String eventId = UUID.randomUUID().toString();
        jmsTemplate.convertAndSend(queue, eventJson(eventId, "student@example.com"));

        assertThat(smtp.waitForIncomingEmail(10_000, 1)).isTrue();
        MimeMessage email = smtp.getReceivedMessages()[0];
        assertThat(email.getAllRecipients()[0].toString()).isEqualTo("student@example.com");
        assertThat(email.getSubject()).isEqualTo("Reservation confirmed: Camera");
        assertThat((String) email.getContent()).contains("Reservation ID: 2", "20.12.2026");

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(repository.findById(eventId))
                        .get().extracting(EmailNotification::getStatus)
                        .isEqualTo(NotificationStatus.SENT));
    }

    @Test
    void duplicateEventIdSendsOnlyOneEmail() throws Exception {
        String eventId = UUID.randomUUID().toString();
        String json = eventJson(eventId, "student@example.com");
        jmsTemplate.convertAndSend(queue, json);
        jmsTemplate.convertAndSend(queue, json);

        assertThat(smtp.waitForIncomingEmail(10_000, 1)).isTrue();
        Thread.sleep(2_000); // give the duplicate time to be (not) processed
        assertThat(smtp.getReceivedMessages()).hasSize(1);
        assertThat(repository.count()).isEqualTo(1);
    }

    @Test
    void failedEmailIsRetriedLater() throws Exception {
        doThrow(new MailSendException("email service unavailable"))
                .doCallRealMethod()
                .when(emailSender).send(any());

        String eventId = UUID.randomUUID().toString();
        jmsTemplate.convertAndSend(queue, eventJson(eventId, "student@example.com"));

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(repository.findById(eventId)).get()
                        .extracting(EmailNotification::getStatus)
                        .isEqualTo(NotificationStatus.RETRY_SCHEDULED));

        assertThat(smtp.waitForIncomingEmail(10_000, 1)).isTrue();
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            EmailNotification stored = repository.findById(eventId).orElseThrow();
            assertThat(stored.getStatus()).isEqualTo(NotificationStatus.SENT);
            assertThat(stored.getAttempts()).isEqualTo(2);
        });
    }

    @Test
    void emailIsMarkedFailedAfterMaxAttempts() {
        doThrow(new MailSendException("email service unavailable"))
                .when(emailSender).send(any());

        String eventId = UUID.randomUUID().toString();
        jmsTemplate.convertAndSend(queue, eventJson(eventId, "student@example.com"));

        // 5 attempts with 1s, 2s, 4s, 8s delays in the test profile
        await().atMost(Duration.ofSeconds(25)).untilAsserted(() -> {
            EmailNotification stored = repository.findById(eventId).orElseThrow();
            assertThat(stored.getStatus()).isEqualTo(NotificationStatus.FAILED);
            assertThat(stored.getAttempts()).isEqualTo(5);
            assertThat(stored.getLastError()).contains("email service unavailable");
        });
        doCallRealMethod().when(emailSender).send(any());
    }

    @Test
    void brokenMessageIsSkippedAndNextEventStillWorks() {
        jmsTemplate.convertAndSend(queue, "this is not json");
        jmsTemplate.convertAndSend(queue, "{\"eventId\":\"x\",\"eventType\":\"SomethingElse\"}");
        String eventId = UUID.randomUUID().toString();
        jmsTemplate.convertAndSend(queue, eventJson(eventId, "student@example.com"));

        assertThat(smtp.waitForIncomingEmail(10_000, 1)).isTrue();
        assertThat(repository.findAll())
                .extracting(EmailNotification::getEventId)
                .containsExactly(eventId);
    }

    /** Same format the reservation application publishes (see root README.md). */
    private static String eventJson(String eventId, String email) {
        return """
                {
                  "eventId": "%s",
                  "eventType": "ReservationCreated",
                  "reservationId": 2,
                  "equipmentId": 1,
                  "equipmentName": "Camera",
                  "studentEmail": "%s",
                  "startDate": "2026-12-20",
                  "endDate": "2026-12-22"
                }
                """.formatted(eventId, email);
    }
}
