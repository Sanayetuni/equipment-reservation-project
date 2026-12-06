# Equipment Reservation Project

Software Architecture final assignment.

Team: San San Aye and Sachini Alwis  
Selected architecture: Event driven

## Responsibilities

- San: Reservation application, remote MariaDB, event publishing.
- Sachini: Separate notification application, event consumption,
  external email service.
- Both: Integration testing, documentation and presentation.

## Architecture

```mermaid
flowchart TD
    U["API client"] --> R["Reservation application :8082"]
    R --> D["Remote MariaDB: reservations and outbox"]
    D --> S["Scheduled event sender"]
    S --> Q["Apache Artemis queue<br/>queue.san_sachini.reservations"]
    Q --> N["Notification application :8083"]
    N --> ND["Remote MariaDB: email_notification"]
    N --> E["External email service (SMTP, Mailtrap)"]
```

## Repository layout

| Folder | Application |
|---|---|
| `/` (root) | Reservation application (San) |
| `notification-service/` | Notification application (Sachini), see [notification-service/README.md](notification-service/README.md) |

The two applications are built and run separately and communicate
only through the ReservationCreated event on the Artemis queue.
Each has its own database.

The reservation application saves a reservation and its event
in one MariaDB transaction.

A scheduled sender checks for pending events every five seconds
and publishes them to Artemis. Failed events remain pending
for retry.

The notification application receives events independently,
stores them in its own database, and sends confirmation emails.
It ignores duplicate eventIds and retries failed emails.

## Current status

Implemented and manually verified:
- Adding and listing equipment.
- Creating reservations.
- Rejecting overlapping bookings with HTTP 409.
- Saving data in remote MariaDB.
- Publishing a JSON event to a durable Artemis queue.
- Marking the outbox event as published.

Notification application (automated tests with embedded broker,
in-memory database and fake SMTP server):
- Consuming ReservationCreated JSON events from the queue.
- Sending a confirmation email for each event.
- Ignoring duplicate eventId values.
- Retrying failed emails and marking them FAILED after 5 attempts.
- Skipping broken messages without blocking the queue.

Still to verify:
- Both applications together with the course Artemis and MariaDB.
- Email delivery through Mailtrap.

## Requirements

- Java 21
- Access to the course MariaDB and Artemis servers
- School VPN when required
- Database and Artemis credentials supplied separately

## Run the reservation application

Set these environment variables in the terminal or IntelliJ:

- DB_PASSWORD: password for the team's MariaDB user
- ARTEMIS_PASSWORD: password for the Artemis queue producer

Do not commit passwords or local run configurations.

On Windows, run from the folder containing pom.xml:

```powershell
.\mvnw.cmd spring-boot:run
```

The reservation application uses http://localhost:8082.

## Run the notification application

See [notification-service/README.md](notification-service/README.md)
for database, email service and environment variable setup. Then:

```powershell
cd notification-service
.\mvnw.cmd spring-boot:run
```

The notification application uses http://localhost:8083.
`GET /api/notifications` shows received events and email status.

## API endpoints

| Method | Path | Purpose |
|---|---|---|
| GET | /api/equipment | List equipment |
| POST | /api/equipment | Add equipment |
| GET | /api/reservations | List reservations |
| POST | /api/reservations | Create a reservation |

Equipment request:

```json
{
  "name": "Camera",
  "category": "Photography"
}
```

Reservation request:

```json
{
  "equipmentId": 1,
  "studentEmail": "student@example.com",
  "startDate": "2026-12-20",
  "endDate": "2026-12-22"
}
```

Use an existing equipment ID and dates that are not in the past.
Both start and end dates are included in the booking.

## Event contract for the notification application

Broker: tcp://86.50.21.248:61616  
Queue: queue.san_sachini.reservations  
Routing: ANYCAST  
Message format: JMS text message containing JSON  
Consumer account: anycast-consumer  
Consumer password: supplied separately in the course instructions

Example payload:

```json
{
  "eventId": "a-unique-event-id",
  "eventType": "ReservationCreated",
  "reservationId": 2,
  "equipmentId": 1,
  "equipmentName": "Camera",
  "studentEmail": "student@example.com",
  "startDate": "2026-12-20",
  "endDate": "2026-12-22"
}
```

Dates use YYYY-MM-DD format.
The consumer should detect duplicate eventId values because
retries can deliver an event more than once.

Run only one reservation application instance with the current
outbox sender implementation.

## AI assistance

AI for understanding of the concept of the project and error hanlding

## Event delivery recovery test

Tested on 4 December 2026.

1. Temporarily configured an incorrect Artemis producer password.
2. Created reservation ID 3 successfully.
3. Confirmed that its event remained in MariaDB with published = 0.
4. Observed repeated delivery warnings in the application logs.
5. Restored the correct password and restarted the application.
6. Confirmed that the existing event changed to published = 1
   without submitting the reservation again.

This demonstrates that pending events survive an application
restart and are retried after the connection is restored.
