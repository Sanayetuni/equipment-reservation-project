# Notification application

Part of the Equipment Reservation Project (event-driven architecture).  
Author: Sachini Alwis

A separate Spring Boot application that:

1. Listens to the Artemis queue `queue.san_sachini.reservations`
   as `anycast-consumer`.
2. Reads `ReservationCreated` events (JMS text messages containing JSON,
   format in the root README.md).
3. Stores every event in its own remote MariaDB database.
4. Sends a confirmation email to the student through an external
   SMTP email service (Mailtrap Email Sandbox by default).
5. Handles delivery failures with automatic retries.
6. Ignores duplicate events by `eventId`.

It runs on http://localhost:8083 and does not share any code or
database tables with the reservation application. The only connection
between the two applications is the event on the queue.

## How it works

```mermaid
flowchart LR
    Q["Artemis queue<br/>queue.san_sachini.reservations"] --> L["ReservationEventListener"]
    L -->|valid event| S["NotificationService"]
    L -->|broken JSON / wrong type| X["logged and skipped"]
    S -->|eventId already stored| D["duplicate ignored"]
    S --> DB["Remote MariaDB<br/>email_notification table"]
    S --> M["ConfirmationEmailSender"]
    M --> E["External SMTP service<br/>(Mailtrap)"]
    R["Retry job every 10 s"] --> DB
    R --> M
```

| Class | Responsibility |
|---|---|
| `ReservationEventListener` | `@JmsListener` on the queue. Converts JSON to `ReservationCreatedEvent`. Skips messages that can never be processed. |
| `NotificationService` | Duplicate check, saves the event, sends the email, schedules retries. |
| `ConfirmationEmailSender` | Builds the email and sends it with Spring's `JavaMailSender` (SMTP). |
| `EmailNotification` | Database row per event: status, attempts, last error, next retry time. |
| `NotificationController` | `GET /api/notifications` shows received events and email status. |

### Duplicate detection

`eventId` is the primary key of the `email_notification` table.
Before sending, the service checks whether the eventId already exists.
If it does, the event is ignored. The insert itself also cannot
create a second row with the same eventId, so even two copies arriving
at the same moment produce only one email.

Duplicates are expected: the reservation application's outbox sender
may publish an event again if it fails after sending.

### Delivery failure handling

| Situation | What happens |
|---|---|
| Email service unreachable, timeout, wrong SMTP credentials | Status `RETRY_SCHEDULED`. Retried after 30 s, 60 s, 120 s, 240 s. |
| Still failing after 5 attempts | Status `FAILED`, error saved in `last_error`. |
| Invalid email message (e.g. unparseable address) | Status `FAILED` immediately (retrying would not help). |
| Database unavailable while receiving | Exception -> the transacted JMS session rolls back, Artemis keeps the message and redelivers it. |
| Message is not valid JSON or not `ReservationCreated` | Logged as an error and acknowledged so it does not block the queue. |
| Notification application is stopped | Events wait in the durable queue and are processed when it starts again. |

Because the event is saved before the email is sent, retries use the
stored data and do not need the message from the queue again. Retries
also continue after a restart.

## Setup

### Requirements

- Java 21
- eduVPN / school VPN connection to the course servers
- A free Mailtrap account (https://mailtrap.io)

### 1. Create the notification database (once)

Connect to the course MariaDB with HeidiSQL as described in the course
instructions and run (choose your own password, do not commit it):

```sql
CREATE DATABASE san_sachini_notifications;
CREATE USER 'san_sachini_notify'@'%' IDENTIFIED BY '<choose-a-password>';
GRANT ALL PRIVILEGES ON san_sachini_notifications.* TO 'san_sachini_notify'@'%';
FLUSH PRIVILEGES;
```

The table `email_notification` is created automatically on first start
(`spring.jpa.hibernate.ddl-auto=update`).

### 2. Get email service credentials (once)

1. Sign up at https://mailtrap.io.
2. Open **Sandboxes**, select your sandbox, open the **Integration** tab
   and choose **SMTP**.
3. Copy the username and password.

Mailtrap Sandbox catches every email in its web inbox instead of
delivering it, so any student address works in the demo.

To send to real inboxes instead, set `MAIL_HOST`, `MAIL_PORT`,
`MAIL_USERNAME`, `MAIL_PASSWORD` and `MAIL_FROM` for another SMTP
provider (for example Gmail with an app password: `smtp.gmail.com`, port `587`).

### 3. Set environment variables

Passwords and API keys are never written in `application.properties`
or committed to Git. Set them as environment variables.

| Variable | Value |
|---|---|
| `NOTIFY_DB_PASSWORD` | password chosen in step 1 |
| `ARTEMIS_CONSUMER_PASSWORD` | `anycast-consumer` password from the course instructions |
| `MAIL_USERNAME` | Mailtrap SMTP username |
| `MAIL_PASSWORD` | Mailtrap SMTP password |

Optional (defaults in brackets): `NOTIFY_DB_URL`
(`jdbc:mariadb://86.50.21.248:3306/san_sachini_notifications`),
`NOTIFY_DB_USERNAME` (`san_sachini_notify`), `ARTEMIS_BROKER_URL`
(`tcp://86.50.21.248:61616`), `MAIL_HOST` (`sandbox.smtp.mailtrap.io`),
`MAIL_PORT` (`2525`), `MAIL_FROM` (`reservations@equipment-reservation.test`).

**PowerShell** (valid for the current terminal window only):

```powershell
$env:NOTIFY_DB_PASSWORD="..."
$env:ARTEMIS_CONSUMER_PASSWORD="..."
$env:MAIL_USERNAME="..."
$env:MAIL_PASSWORD="..."
```

**IntelliJ IDEA:** Run -> Edit Configurations -> NotificationServiceApplication
-> Environment variables:
`NOTIFY_DB_PASSWORD=...;ARTEMIS_CONSUMER_PASSWORD=...;MAIL_USERNAME=...;MAIL_PASSWORD=...`  
The `.idea` folder is in `.gitignore`, so the run configuration is not committed.

### 4. Run

From the `notification-service` folder:

```powershell
.\mvnw.cmd spring-boot:run
```

(macOS/Linux: `./mvnw spring-boot:run`)

The log shows the listener connecting to Artemis. In the Artemis web
console the queue `queue.san_sachini.reservations` now has one consumer.

## Demo: reservation event -> confirmation email

1. Start the reservation application (root folder, port 8082).
2. Start the notification application (this folder, port 8083).
3. Create a reservation:

   ```powershell
   Invoke-RestMethod -Method Post -Uri http://localhost:8082/api/reservations `
     -ContentType "application/json" `
     -Body '{"equipmentId":1,"studentEmail":"student@example.com","startDate":"2026-12-20","endDate":"2026-12-22"}'
   ```

4. Within about 5 seconds the reservation application publishes the event
   and the notification log shows:
   `Confirmation email sent to student@example.com for event ...`
5. Open the Mailtrap sandbox inbox: the email
   "Reservation confirmed: Camera" is there.
6. Check the status: http://localhost:8083/api/notifications (status `SENT`).

### Extra demos

- **Notification application offline:** stop it, create a reservation,
  see the message waiting in the Artemis console, start the application
  again -> the email is sent.
- **Email service failure and recovery:** start with a wrong
  `MAIL_PASSWORD`, create a reservation -> status `RETRY_SCHEDULED`
  with the error in `lastError`. Stop, set the correct password, start
  again -> the retry job sends the email and the status becomes `SENT`.
- **Duplicate event:** in the Artemis console, send a message to the
  queue with the same JSON (same `eventId`) twice -> only one email,
  the log shows `Duplicate event ... ignored`.

## Tests

```powershell
.\mvnw.cmd test
```

The tests need no VPN or passwords. They start an embedded Artemis
broker, an in-memory H2 database and a GreenMail fake SMTP server, and
check that:

- a ReservationCreated message results in a confirmation email,
- the same eventId twice sends only one email,
- a failed email is retried and then sent,
- an email is marked `FAILED` after 5 failed attempts,
- broken messages are skipped and do not block later events.
