## Product

We build a move order tracker for a moving company. Dispatchers take orders, price them, book crews and
start moves; managers complete them (the money is settled first), run the crews, the staff and the report.
[Final](#final-on-the-server) is the server and what the session asked for;
[Midterm 2](#midterm-2-the-whole-back-office) is the whole back office; the sections after it are the labs
in the order they were built.

## Final: on the server

The defense runs on a public server, not on a laptop. GitHub Actions tests every push and every pull
request; a green push to `main` is deployed to Render.

| What | Where |
|---|---|
| The back office | **https://FILL-IN.onrender.com/** |
| Health | **https://FILL-IN.onrender.com/actuator/health** → 200 `{"status":"UP"}` |
| API | https://FILL-IN.onrender.com/swagger-ui.html |
| Database | Render PostgreSQL 16, free plan, created on **FILL-IN (YYYY-MM-DD)** |
| Deploys | the `deploy` job of each green run on `main`: https://github.com/warfolame/corporate-dev/actions |

The free plan has two catches. The web service **sleeps** after about 15 minutes without a request, and
the first request then takes about a minute: open the health URL before the defense. The free database
**expires 30 days after its creation date** (above): if the defense is later than that, a new database
is created and its four values go into the web service's env vars (the schema comes back by itself:
Flyway V1..V5 on an empty database).

### From a push to the server

```text
pull request      -> verify                                   (stops here)
push, any branch  -> verify -> image
push to main      -> verify -> image -> deploy -> Render builds the Dockerfile of main -> health 200
```

| Job | Runs on | Does |
|---|---|---|
| `verify` (CI) | every push, every pull request | `mvn -B -ntp verify` against a PostgreSQL 16 service, dev profile |
| `image` | pushes, after `verify` is green | builds the image, starts it with `prod` and `-e` settings only, checks health, the 5 migrations and the first login |
| `deploy` (CD) | pushes to `main`, after `verify` and `image` are green | one `POST` to the Render deploy hook |

The deploy hook is a URL that starts a deploy. Whoever has it can redeploy, so it is the repository
secret `RENDER_DEPLOY_HOOK` (GitHub: Settings → Secrets and variables → Actions), not a line in a file.
`ci.yml` reads it as `${{ secrets.RENDER_DEPLOY_HOOK }}`; GitHub masks it in the log, and a pull request
from a fork never gets it. Without the secret the job fails with one clear line instead of deploying
nothing quietly.

**Auto-deploy is off** on Render. Render deploys only when the hook is called, and the hook is called only
after a green `verify`: a red commit on `main` never reaches the server.

### Render: one web service, one database

| Render | Setting |
|---|---|
| PostgreSQL | free, version 16, the same region as the web service |
| Web service | runtime **Docker**, this repository, branch `main`, `Dockerfile` at the root, health check path `/actuator/health`, auto-deploy **off** |

The web service's environment (the names are the ones in git; the values are only on Render):

| Variable | Value |
|---|---|
| `SPRING_PROFILES_ACTIVE` | `prod` |
| `CSS_DB_URL` | `jdbc:postgresql://<internal host>:5432/<database>`: the host and database from the database's page. Render's own `postgresql://user:password@...` string is not a JDBC URL |
| `CSS_DB_USER` | from the database's page |
| `CSS_DB_PASSWORD` | from the database's page |
| `CSS_JWT_SECRET` | 64 random hex characters (`openssl rand -hex 32`) |
| `APP_DOWNSTREAM_BASEURL` | the payment provider. For the demo `https://httpbin.org/anything`: it answers 200 to any `POST`, so a settlement succeeds |
| `CSS_BOOTSTRAP_MANAGER`, `CSS_BOOTSTRAP_PASSWORD` | the first manager (password 12+ characters); created once, while `app_user` has no manager |

Not set on purpose: `PORT` (Render sets it; `server.port: ${PORT:8080}` reads it) and
`APP_NOTIFICATIONS_BASEURL` (the SMS gateway then uses the provider's address). The server has no dev
users and no demo data: the bootstrap manager signs in, adds a dispatcher on *Staff* and crews on
*Crews*, and the flow starts from an empty list.

### Two Maven modules

```text
move-order-tracker            pom: the parent, Spring Boot 4.1.1, Java 21, the two modules
├── move-order-domain         jar: package domain. No compile dependency at all: no Spring, no spring-web,
│                             no JPA, no JDBC, no HTTP. Test scope: JUnit 5 and Mockito
└── move-order-app            the Spring Boot application: handler, config, persistence, client, the page,
                              the Flyway migrations. Depends on move-order-domain.
                              Builds move-order-app/target/move-order-tracker-0.8.0-SNAPSHOT.jar
```

The rule "the domain has no Spring" is no longer a grep: `move-order-domain` cannot import
`org.springframework` because Spring is not on its classpath, so such an import does not compile.
`mvn -pl move-order-domain dependency:tree` lists no Spring artifact.

### JPA next to JDBC

The `move_order` row is written and counted through JPA:

| Class (package `persistence`) | What |
|---|---|
| `MoveOrderEntity` | `@Entity @Table(name = "move_order")`: the columns of V1 + V2; `toDomain()` and `of(...)` map it to the domain `MoveOrder` |
| `MoveOrderRepository` | `JpaRepository<MoveOrderEntity, UUID>` with `countByBusinessKey` |

`MoveOrderService.register` (v1 and v2) calls `rows.saveAndFlush(...)`: the `INSERT` runs at once, so a
second order with the same number fails right there (PostgreSQL `23505`) and becomes `DuplicateMoveOrder`,
409. `MoveOrderService.count` is `countByBusinessKey`. The locked reads (`SELECT ... FOR UPDATE`), the
list with filters, the history and the report stay JDBC: they are SQL we want to see. One transaction
manager (JPA's) serves both, so a new order and its `CREATED` history row commit or roll back together.

Flyway owns the schema. Hibernate has `ddl-auto: validate`: at startup it checks the entity against the
table Flyway made and stops the application if a column is missing or has the wrong type; it never
creates or changes a table. `open-in-view: false`: no database work after the controller returns.

### What the final asked for, and where it is

| Criterion | Where |
|---|---|
| CD after CI, only on `main` | `deploy` job in [`ci.yml`](.github/workflows/ci.yml); a pull request stops at `verify` |
| the hook is a secret | `RENDER_DEPLOY_HOOK`, GitHub Actions secret; not in git |
| one Docker web service + PostgreSQL, `prod` | [Render](#render-one-web-service-one-database); env names above |
| two modules, the domain without Spring | [Two Maven modules](#two-maven-modules) |
| JPA `@Entity`, persist and count through JPA | [JPA next to JDBC](#jpa-next-to-jdbc) |
| the status table | [exactly four rows](#status-table), the same four in `MoveOrderPolicyTest.moveFollowsStatusTable` |
| tests clean the tables with `DELETE` | `TestDatabase`: `DELETE FROM` children first, no `DROP`, no `TRUNCATE`; the count test (`MoveOrderStorageTest`) is not `@Transactional` |
| logout | the page drops the token, then calls `GET /api/me` without it; the server answers **401** and the page says "You are signed out" (the 401 is in the technical log) |
| the page reads like a product | no `HTTP 200`, codes or API paths in the messages; a declined payment or a server problem has a "reference for support" (the correlation id); see [The auth page](#the-auth-page) |
| one pull request per lab | story ids in the title, the lab's checklist in the body |
| Jira | board `MOVE`: stories MOVE-1 … MOVE-17 (see [`JIRA.md`](JIRA.md)), one per lab step, the same ids as the commits and pull requests |

## Midterm 2: the whole back office

After Lab 6 the teacher asked for a bigger product: one table and one locked action were too dry. So the
freeze was lifted (see [`CHANGELOG.md`](CHANGELOG.md)) and the tracker grew into the back office of a
moving company. It is still **one** Spring Boot application, **one** PostgreSQL and **one** image.

### What it does now

| Who | Does | Where |
|---|---|---|
| dispatcher | takes an order: customer, phone, from, to, rooms, distance, floor, elevator; sees the price while typing | tab *New order*: `POST /api/v2/quotes`, `POST /api/v2/move-orders` |
| dispatcher | records the deposit, books a crew for a day, starts the move, cancels with a reason | order card: `/deposit`, `/schedule`, `/start`, `/cancel` |
| manager | completes the move: the payment provider settles the money first | `/complete` (Lab 6) |
| manager | adds crews and switches them off, sees the report, adds staff logins | tabs *Crews*, *Reports*, *Staff* |
| customer | gets an SMS when the crew is booked, the move is cancelled or completed | `POST {app.notifications.base-url}/notifications`, a side effect |
| everyone | reads the history of an order: what happened, who did it, when, with which correlation id | `GET /api/v2/move-orders/{id}/history` |

The page at `http://localhost:8080/` is the whole back office: orders with filters, search and pages; the
order card with only the buttons its status and the role allow; a new-order form with a live price; crews
free or busy on a day; the report (manager); staff (manager). Messages are plain sentences for the
people who use it; the requests with their `X-Correlation-Id` are in a technical log folded away at the
bottom (see [The auth page](#the-auth-page)).

### Lifecycle

```text
REQUESTED --deposit--> REQUESTED (paid) --book crew + day--> SCHEDULED --start, on that day--> IN_PROGRESS
    |                                                            |                                |
    +---------------- cancel, with a reason ---------------------+                                | complete (MANAGER):
                              |                                                                   | the provider settles,
                              v                                                                   v then the row moves
                          CANCELLED  (the crew's day is free again)                           COMPLETED
```

| Rule | Who checks it | Answer when broken |
|---|---|---|
| the [Status table](#status-table) and the full lifecycle below | `TransitionRule` (`MoveOrderPolicy`) | 409 `INVALID_TRANSITION` |
| no crew is booked before the deposit | `DepositRequiredRule` | 409 `INVALID_TRANSITION` |
| one move per crew per day | PostgreSQL: `UNIQUE (crew_id, move_date)` in `crew_booking` | 409 `CREW_BUSY` |
| a crew of N movers takes up to 2N rooms; an inactive crew takes nothing | `Crew.checkCanTake` | 409 `CREW_UNAVAILABLE` |
| no booking for a day in the past (Asia/Almaty) | `MoveOrderService.schedule` | 400 `VALIDATION` |
| no start before the booked day | `MoveOrderService.start` | 409 `INVALID_TRANSITION` |
| a cancel has a reason | `CancelRequest` and the `CHECK` `move_order_cancel_has_reason` | 400 `VALIDATION` |

The [Status table](#status-table) keeps its four rows from Lab 1. The whole lifecycle, with the rows
midterm 2 added, is this; `MoveOrderPolicyTest` holds both tables, each in its own `@CsvSource`:

| From        | To          | Allowed | Reason                                                  |
|-------------|-------------|---------|---------------------------------------------------------|
| IN_PROGRESS | COMPLETED   | yes     | the money is settled, the move is closed                |
| REQUESTED   | CANCELLED   | yes     | the customer called it off before a crew was booked     |
| SCHEDULED   | CANCELLED   | yes     | called off after booking: the crew's day is freed       |
| IN_PROGRESS | CANCELLED   | no      | the crew is already carrying the boxes                  |
| CANCELLED   | SCHEDULED   | no      | a cancelled order stays cancelled: take a new order     |
| COMPLETED   | CANCELLED   | no      | a settled order is never cancelled                      |

- **IN_PROGRESS → CANCELLED.** The crew is at work and paid by the hour; a stop halfway is still a move to
  complete and bill, not an order that never happened.
- **CANCELLED → anything.** The crew's day was given to someone else. A customer who calls back is a new
  order with today's price.

Two dispatchers who book the same crew for the same day at the same moment both pass the Java check;
the database lets one row in and the other gets 409 `CREW_BUSY` (`ScheduleSideEffectsTest` runs that race
on two threads).

### Price

The tariff is configuration (`app.pricing` in `application.yaml`, bound to `PricingProperties`).
`PriceCalculator` (domain, no Spring) turns it into lines a customer can check:

| Line | Tariff | 3 rooms, 6 km, 4th floor, no elevator |
|---|---|---|
| Call-out: truck, crew, packing | `base-kzt: 20000` | 20,000 |
| Rooms | `per-room-kzt: 15000` | 45,000 |
| Distance after the first `included-km: 5` | `per-km-kzt: 400` | 400 |
| Stairs, only without an elevator above the 1st floor | `stairs-per-floor-per-room-kzt: 1500` | 13,500 |
| **Total** | | **78,900** |
| Deposit: `deposit-percent: 20`, rounded **up** to 100 | | 15,800 |

The price is stored with the order when it is taken. A new tariff changes new quotes, never an order the
customer already agreed to.

### API v2, and what happens to v1

| Method and path | Role | Success | Errors of its own |
|---|---|---|---|
| `POST /api/v2/quotes` | both | 200 lines, total, deposit | 400 |
| `POST /api/v2/move-orders` | both | 201 + `Location`, the card | 400, 409 `DUPLICATE` |
| `GET /api/v2/move-orders?status=&q=&page=&size=` | both | 200 page (phones masked: `+7 7** *** **01`) | 400 (bad status, size not 1..100) |
| `GET /api/v2/move-orders/{id}` | both | 200 card with `actions` for this role | 400 (not a UUID), 404 |
| `GET /api/v2/move-orders/{id}/history` | both | 200 events | 404 |
| `POST /api/v2/move-orders/{id}/deposit` | both | 200 (twice is still one event) | 404, 409 |
| `POST /api/v2/move-orders/{id}/schedule` `{crewId, moveDate}` | both | 200 | 400, 404, 409 `INVALID_TRANSITION` / `CREW_BUSY` / `CREW_UNAVAILABLE` |
| `POST /api/v2/move-orders/{id}/start` | both | 200 | 409 |
| `POST /api/v2/move-orders/{id}/complete` | **MANAGER** | 200 | 403, 409, 422 `DOWNSTREAM_REJECTED`, 503 `DOWNSTREAM` |
| `POST /api/v2/move-orders/{id}/cancel` `{reason}` | both | 200 | 400, 409 |
| `GET /api/v2/crews?freeOn=` | both | 200 crews, `free` on that day | 400 |
| `POST /api/v2/crews`, `.../{id}/deactivate`, `.../{id}/activate` | **MANAGER** | 201 / 200 | 400, 403, 404, 409 `DUPLICATE` |
| `GET /api/v2/reports/summary` | **MANAGER** | 200 | 403 |
| `GET /api/v2/staff`, `POST /api/v2/staff`, `.../{username}/disable`, `.../enable` | **MANAGER** | 200 / 201 | 400, 403, 404, 409 `DUPLICATE` |

Every error, in v1 and v2, is the same body: `{"code", "message", "correlationId"}`. Codes: `VALIDATION`,
`UNAUTHENTICATED`, `FORBIDDEN`, `NOT_FOUND`, `DUPLICATE`, `INVALID_TRANSITION`, `CREW_BUSY`,
`CREW_UNAVAILABLE`, `DOWNSTREAM_REJECTED`, `DOWNSTREAM`.

**Why a v2 and not a bigger v1.** A new order now needs a customer, addresses and the size of the move:
new *required* fields. Adding them to `POST /api/v1/move-orders` would turn every old client's request
into a 400. New endpoints or new optional fields would have been fine in v1; a new required field is a
breaking change, so it gets a new version. v1 keeps its paths, bodies and codes, is marked
`deprecated` in `/swagger-ui.html`, and every v1 answer says so in headers:

```text
Deprecation: @1797033600                       (since 2026-12-12)
Sunset: Tue, 01 Jun 2027 00:00:00 GMT          (v1 may be removed after this day)
Link: </api/v2/move-orders>; rel="successor-version"
```

### Who may do what

| Action | DISPATCHER | MANAGER | First lock (URL rule) | Second lock |
|---|---|---|---|---|
| orders, quotes, deposit, book, start, cancel, crews list | yes | yes | `/api/v1/**`, `/api/v2/**` authenticated with a role | the status rules |
| complete (settle money) | **403** | yes | `POST /api/v*/move-orders/*/complete` | `@PreAuthorize` on `MoveOrderService.complete` |
| add or switch off a crew | **403** | yes | `POST /api/v2/crews`, `/api/v2/crews/**` | `@PreAuthorize` on `CrewService` |
| report | **403** | yes | `/api/v2/reports/**` | `@PreAuthorize` on `ReportService` |
| staff logins | **403** | yes | `/api/v2/staff`, `/api/v2/staff/**` | `@PreAuthorize` on `StaffService` |

Staff logins live in the table `app_user` as BCrypt hashes (`{bcrypt}$2a$10$...`), never as text, and
never in a log line. A disabled login cannot sign in again; a token it already has works until it
expires (15 minutes): that is the price of stateless JWT, and we accept it. A manager cannot disable
their own login. In `dev` the two classroom users still exist in memory (`aliya`, `nurlan`); in `prod`
there are none, and the first manager comes from `CSS_BOOTSTRAP_MANAGER` and `CSS_BOOTSTRAP_PASSWORD`
(both or neither, password 12+ characters), created only while `app_user` has no manager.

### Schema: Flyway

The hand-written `schema.sql` became migrations in
[`move-order-app/src/main/resources/db/migration`](move-order-app/src/main/resources/db/migration). Flyway runs them when the app starts,
in every profile, and writes what it did into `flyway_schema_history`.

| Version | Adds |
|---|---|
| `V1__move_order.sql` | the Lab 3 table, exactly as it was |
| `V2__move_details_and_cancel.sql` | customer, addresses, rooms, distance, floor, elevator, price, deposit, `cancel_reason`, `updated_at`; status `CANCELLED`; a cancel needs a reason (`CHECK`); index for the list |
| `V3__crews.sql` | `crew` (name `UNIQUE`, size 2..8), `crew_booking` with `UNIQUE (crew_id, move_date)` |
| `V4__move_order_event.sql` | the history: type, status, actor, note, correlation id, time |
| `V5__app_user.sql` | staff logins: username (`CHECK` on the format), hash, role, enabled |

A database from Labs 3–6 already has the V1 table: `baseline-on-migrate: true` with `baseline-version: 1`
marks it as V1 and runs V2..V5 on top, no data lost. A migration that ran is never edited; a change is a
new `V6__...`. The demo data is not a migration: `db/dev/afterMigrate.sql` is in the `dev` locations
only and puts three crews and five orders (one per status) back on every dev start.

### Integrations: one required call, one side effect

| | Settlement (payment provider) | SMS (notification gateway) |
|---|---|---|
| Call | `POST {app.downstream.base-url}/settlements` | `POST {app.notifications.base-url}/notifications` `{orderNumber, event}` |
| Required? | **required**: no settlement, no `COMPLETED` | **side effect**: the order is right without it |
| When | inside the transaction, before the row moves | **after the commit** (`@TransactionalEventListener(AFTER_COMMIT)`) |
| Timeout | `2s` | `1s` |
| If it fails | 503 / 422, the row stays `IN_PROGRESS`, nothing is written | a WARN line and `notifications{outcome="failed"}` + 1; the booking, cancel or completion **stays** |
| If our transaction rolls back | the provider was asked, nothing changes on our side; the next click asks again | **nothing is sent** (no SMS about a booking that did not happen) |
| Retry | no: money is not sent twice blindly, the manager clicks again | no: an SMS twice is worse than none |
| Correlation id | `X-Correlation-Id` header | the same header: the page's id reaches both |

What we never retry automatically: anything that moves money (`/settlements`), anything that a person
reads (`/notifications`), and a 4xx (the request itself is wrong; sending it again gets the same
answer). A retry is a new request from a person, and it is safe: completing a `COMPLETED` order is 200
without a second settlement, recording a paid deposit is 200 without a second event.

### Signals: logs, metrics, traces

| Signal | What we have |
|---|---|
| Logs | every line in a request has `correlationId=`; one INFO per notified customer, one WARN per failed SMS, one line per failed settlement; ids and statuses only, no names, phones, passwords or tokens |
| Metrics | Micrometer counters `move_orders.events{type}` (one per history event) and `notifications{outcome}`; `http.client.requests` for both outbound clients. In-process: `/actuator/metrics` stays 404 |
| Traces | no tracing system. The correlation id is our trace id: the page makes it, it goes through the app to the provider and the SMS gateway, and it is **stored** in the history row of every change |

### Architecture: a modular monolith

| Module | Tables it writes | Code | Talks to others through |
|---|---|---|---|
| Orders | `move_order` | `MoveOrderService`, `MoveOrderRepository` (JPA), `MoveOrderJdbc`, `MoveOrderPolicy`, rules | the service methods |
| Crews and booking | `crew`, `crew_booking` | `CrewService`, `CrewJdbc`, `Crew` | called by Orders inside the same transaction |
| Pricing | none | `PriceCalculator`, `Tariff` | a pure function |
| History | `move_order_event` | `MoveOrderEventJdbc` | written by Orders |
| Payments | none (the provider's) | port `DepositPayments`, adapter `PaymentsClient` | a port |
| Notifications | none (the gateway's) | port `CustomerNotifications`, `CustomerNotifier`, `NotificationsClient` | an event after commit |
| Staff and auth | `app_user` | `StaffService`, `StaffJdbc`, `UsersConfig`, `TokenService` | Spring Security |
| Reports | none, reads all | `ReportService`, `ReportJdbc` | read-only SQL |

The packages are still the Lab 1 layers (`domain`, `config`, `persistence`, `client`, `handler`); since
the final `domain` is its own Maven module (see [Two Maven modules](#two-maven-modules)). The business
module borders are the ports, the events and the tables each module writes.

**What could become a service later, in this order:**

1. **Notifications.** It already talks to the rest only through one event after the commit, and its
   failure does not matter to an order. As a service it would read order events from a queue (an outbox
   table in our database, a broker in between). Not now: one SMS gateway does not need a second
   deployable, a broker and a second on-call.
2. **Reports.** Read-only. When the numbers get heavy they move to a replica or a warehouse, not to a
   new API.
3. **Pricing**, only if the website or a partner must quote without our back office. Today it is
   one class.

**What stays together:** booking a crew and moving the order to `SCHEDULED` are one commit; the
`UNIQUE` constraint decides a race in the same database. Split into two services, that is a saga with
compensations for a two-row write.

### Trade-offs

| Choice | We get | We pay |
|---|---|---|
| **modular monolith**, not microservices | one deploy, one transaction for booking + status, one place to read the logs | one team's release train; a slow report shares the CPU with the dispatchers |
| SMS **after the commit**, no outbox | no broker, an SMS never announces a change that rolled back | if the app dies between the commit and the send, that SMS is lost; the outbox is the next step |
| **JPA for the new row, JDBC for the rest** | insert and count in a few lines; every lock (`FOR UPDATE`), filter and report is visible SQL | two ways to one table; `saveAndFlush` so the insert runs before the JDBC history row |
| **stateless JWT** | no session table, any instance checks a token | a disabled login keeps its token up to 15 minutes |
| **v1 kept** next to v2 | old clients keep working until the sunset | two controllers to keep correct |

### One production failure, step by step

*The payment provider is down at the end of a move.*

1. The manager clicks **Complete and settle**. The page sends `X-Correlation-Id: page-ed7d76046b36`.
2. `RestClient` gives up after `2s`; `PaymentsClient` turns that into `DownstreamUnavailable`.
3. Nothing was written: the transaction rolls back, the row is `IN_PROGRESS`, no `COMPLETED` event, no SMS.
4. The manager sees **503 `DOWNSTREAM`** and the same `correlationId`. Support searches the log for it and
   finds the settlement line with the order number and the reason.
5. When the provider is back, the manager clicks again: **200 `COMPLETED`**, one settlement. A third
   click is 200 again, and the provider sees nothing new.

The same story for the SMS gateway ends differently, on purpose: the booking stays, the log has
`customer NOT notified ... (side effect: the change stays)`, and `notifications{outcome="failed"}` grows.

### Week 15: the 5-minute demo

| Topic | Show |
|---|---|
| running API | `/actuator/health` 200, `/swagger-ui.html` with v1 (deprecated) and v2 |
| a business flow | as `aliya`: new order (price appears) → deposit → book a crew → start |
| duplicate business key | send the same order again: 409 `DUPLICATE`, still one row |
| locked action | as `aliya`: *Complete (manager only)* → "You do not have permission" (403 in the technical log); as `nurlan`: complete → 200 |
| downstream timeout | provider stopped → 503 `DOWNSTREAM`, the order stays `IN_PROGRESS`; provider back → 200 |
| a race the database decides | book a busy crew → 409 `CREW_BUSY` |
| a production failure | the story above, with the correlation id from the page found in the log |
| an architecture trade-off | modular monolith vs microservices: what could leave first (Notifications) and why booking stays |

### Tests added for this part

| Test | What it locks |
|---|---|
| `PriceCalculatorTest`, `MoveDetailsTest`, `CrewTest` | the tariff by hand, deposit rounding, masked phones, crew size |
| `MoveOrderPolicyTest` | the status table (4 rows) and the rest of the lifecycle with `CANCELLED` (6 rows), each in its own `@CsvSource` |
| `OrdersV2ApiTest` | the whole flow over HTTP on PostgreSQL: 201 + price, 409 `DUPLICATE` with one row, 400 bodies, list filters and masking, deposit → book → start → 403 → 200 with one settlement, the history with actors and the caller's correlation id, 503 keeps `IN_PROGRESS`, `CREW_BUSY`, `CREW_UNAVAILABLE`, past day, start before the day, cancel frees the day, v1 deprecation headers |
| `BackOfficeV2ApiTest` | crews, report and staff: a dispatcher gets 403 and nothing is written; a new login signs in, a disabled one cannot; the hash is BCrypt |
| `ScheduleSideEffectsTest` | the SMS after commit; a failed SMS is counted and the booking stays; a rolled-back booking sends nothing; two threads, one crew, one day: one wins |
| `StaffBootstrapTest` | the first prod manager: once, both values or neither, 12+ characters |
| `MigrationsTest` | V1..V5 ran; the database itself refuses a cancel without a reason, an unknown status, a crew of one; the dev seed survives a crew that took a demo name |


## Core item

A **move order** is one customer's move from address A to address B.
Every order (`MoveOrder`) has two identifiers, a title, a status (`MoveOrderStatus`)
and a flag that says whether the customer has paid the deposit:

| Field    | Type              | Example                            | Who creates it        |
|----------|-------------------|------------------------------------|-----------------------|
| `id`     | `MoveOrderId`     | a UUID                             | `MoveOrderId.newId()` |
| `number` | `MoveOrderNumber` | `MO-2026-0042`                     | the sales process     |
| `title`  | `String`          | `2-room flat: Abay 10 -> Dostyk 5` | the sales manager     |

`id` is the surrogate key: it never changes and nobody types it. `number` is the business key:
it is in the customer's email, and one number belongs to at most one order.
Null or blank values are rejected in the constructors.

Statuses:

`REQUESTED` → `SCHEDULED` → `IN_PROGRESS` → `COMPLETED`, and `CANCELLED` from `REQUESTED` or `SCHEDULED`
(midterm 2)

`MoveOrderPolicy.move(from, to)` returns the new status if the change is allowed
and throws `IllegalStateException` if it is forbidden.

## Status table

| From      | To          | Allowed | Reason                                                            |
|-----------|-------------|---------|-------------------------------------------------------------------|
| REQUESTED | SCHEDULED   | yes     | crew and date assigned                                            |
| SCHEDULED | IN_PROGRESS | yes     | crew arrived, move started                                        |
| REQUESTED | COMPLETED   | no      | cannot close an order with no crew scheduled (skipped scheduling) |
| COMPLETED | IN_PROGRESS | no      | cannot reopen a completed, paid order                             |

Two allowed changes, two forbidden ones. The rest of the lifecycle (complete, cancel) is in
[Midterm 2: Lifecycle](#lifecycle).

## Forbidden — why

- **REQUESTED → COMPLETED.** A requested order has no crew and no date, so nobody has done the move yet.
  If it could be closed right away, the company would mark as done (and bill for) a move that never happened,
  and the customer would be left without movers. An order must be scheduled and actually started first.
- **COMPLETED → IN_PROGRESS.** A completed order is already paid, and the crew has already been paid for it.
  Reopening it would change closed financial records and the crew's work history.
  Any extra work (a forgotten box, a damage claim) is a new order with its own price.

## Rules

Every status change goes through one `MoveOrderRule`. Two rules implement it:

| Rule                  | What it checks                                                                       |
|-----------------------|--------------------------------------------------------------------------------------|
| `TransitionRule`      | the status table above (`MoveOrderPolicy`)                                           |
| `DepositRequiredRule` | stop-factor: no `SCHEDULED` while the deposit is unpaid — no crew is booked for free |

The table allows `REQUESTED → SCHEDULED`, but the stop-factor still blocks it until the deposit is paid.
`MoveOrderRuleChain` checks both in order; `MoveOrderRulesConfig` builds the chain as a `@Bean`,
and `MoveOrderService` (`@Service`) gets it injected as a `MoveOrderRule`.

## Outbound port

The deposit is paid to an outside payment provider. The domain owns the port
`DepositPayments` (`isDepositPaid(number)`); `DepositConfirmation` asks it and marks the
order paid. If the provider fails (timeout, 503), the caller gets our `PaymentsUnavailable`
with the order number, not the provider's stack trace.

The adapter `PaymentsClient` (`client`) gets the provider's base URL and timeout from yaml (Lab 4).
Since Lab 6 the port has a second method, `settle(number)`, and the adapter really calls it over
HTTP: see [Downstream](#downstream). `isDepositPaid` is still not wired to HTTP (no endpoint schedules
an order). In `DepositConfirmationTest` the port is a Mockito mock.

## Downstream

One call to another system, on the locked action from Lab 5. **A timeout fails the action: the move
order is not completed.**

| | |
|---|---|
| What we call | the payment provider, `POST {app.downstream.base-url}/settlements` |
| Body | `{"orderNumber": "MO-2026-0001"}`: the business key only, no title, no name, no amount |
| Headers | `Content-Type: application/json`, `X-Correlation-Id: <the id of the incoming request>` |
| When | inside `POST /api/v1/move-orders/{id}/complete`, **before** `IN_PROGRESS -> COMPLETED` is written |
| Required or side effect | **required**: settling the money is part of completing |
| Timeout | `app.downstream.timeout`, `2s` in dev: connect timeout and read timeout of the `RestClient` |
| After a timeout | HTTP **503** `DOWNSTREAM` `downstream unavailable`; the row is still **`IN_PROGRESS`** |

Why required: Lab 1 says a `COMPLETED` order is billed and paid, and can never go back to
`IN_PROGRESS`. If we wrote `COMPLETED` while the provider was silent, the order would claim money that
was never settled, and nobody could reopen it to fix that. So no settlement, no `COMPLETED`.

### The column we picked

| | Required call (our settlement) |
|---|---|
| When | before the status change, inside the transaction that holds the row lock (`FOR UPDATE`) |
| Timeout, no connection, 429 or 5xx | **503** `DOWNSTREAM` `downstream unavailable`. Row unchanged: `IN_PROGRESS` |
| Other 4xx (400, 401, 404, 409, ...) | **422** `DOWNSTREAM_REJECTED` `downstream rejected the request`. Row unchanged |
| 2xx in time | `COMPLETED` is written, **200** with the order (the Lab 5 success status) |
| What we log | one INFO line with `correlationId=`, the order number and id, and the domain error |
| Second time | the row already moved: the service returns it, **200**, and does **not** call the provider again |

| Their answer                   | Domain exception        | Our answer                 | POSTs in this request |
|--------------------------------|-------------------------|----------------------------|-----------------------|
| 2xx in time                    | none                    | 200 `COMPLETED`            | 1                     |
| timeout, connection refused    | `DownstreamUnavailable` | 503 `DOWNSTREAM`           | 1                     |
| 429, 500, 502, 503, 504        | `DownstreamUnavailable` | 503 `DOWNSTREAM`           | 1                     |
| 400, 401, 404, 409, 422        | `DownstreamRejected`    | 422 `DOWNSTREAM_REJECTED`  | 1                     |
| (order not `IN_PROGRESS`)      | `TransitionNotAllowed`  | 409 `INVALID_TRANSITION`   | 0                     |
| (order already `COMPLETED`)    | none                    | 200 `COMPLETED`            | 0                     |
| (a dispatcher)                 | —                       | 403 `FORBIDDEN`            | 0                     |

The order inside `MoveOrderService.complete`: read the row `FOR UPDATE` → already `COMPLETED`? return
it → the Lab 2 rules (409 before any call) → `payments.settle(number)` once → write `COMPLETED` → log.
If `settle` throws, nothing has been written and the transaction rolls back. The row lock is held for
at most the timeout, so two managers cannot settle the same order at the same time.

**Lab 5 changed in one row:** completing an order that is already `COMPLETED` used to be
`409 INVALID_TRANSITION`. Lab 6 makes it a safe retry: `200` with the order as it is, and no second
settlement. `REQUESTED` and `SCHEDULED` are still 409.

**No retry.** The POST is attempted once; there is no loop around it. A settlement is not safe to
send twice blindly, so a retry is the caller's choice, as a new request (after a 503 the manager
clicks again). No read to retry: `isDepositPaid` (Lab 3) has no HTTP path that calls it.

### The code

| Piece | Where | What |
|---|---|---|
| `DepositPayments.settle(number)` | `domain` | the port; no Spring, no `java.net.http` |
| `DownstreamUnavailable`, `DownstreamRejected` | `domain` | "try later" and "they refused", both `RuntimeException`, no Spring import |
| `PaymentsConfig.downstream(builder, props)` | `config` | the `RestClient`: `baseUrl` from `DownstreamProperties`, `SimpleClientHttpRequestFactory` with connect and read timeout = `props.timeout()`, an interceptor that copies `X-Correlation-Id` from the MDC |
| `PaymentsClient` | `client` | `POST /settlements`, `toBodilessEntity()`; `ResourceAccessException` (no status) and `RestClientResponseException` (4xx/5xx) become the two domain types: 429 or `>= 500` is unavailable, every other non-2xx is rejected |
| `ApiErrorAdvice` | `handler` | `DownstreamUnavailable` → 503 `DOWNSTREAM`, `DownstreamRejected` → 422 `DOWNSTREAM_REJECTED`, same `code` / `message` / `correlationId` body as Lab 4 |

The `@Bean` passes Boot's own `RestClient.Builder` into `downstream(...)`, so every call is timed by
Micrometer. The socket test passes `RestClient.builder()` with 200ms and starts no Spring. There is no
second timeout property and no URL in Java; `application-dev.yaml` still says `timeout: 2s`.

`/swagger-ui.html` lists **503** and **422** on `POST /api/v1/move-orders/{id}/complete` only.

### One correlation id

`CorrelationFilter` (`handler`, `@Order(HIGHEST_PRECEDENCE)`, so before Spring Security) chooses the
id once: the caller's `X-Correlation-Id` if it is usable, otherwise one new UUID. Blank, longer than
64 characters, or containing a space or a control character is not usable. It echoes the header,
puts the id into the MDC as `correlationId`, and clears the MDC when the request ends.
`ApiErrorAdvice`, the 401 entry point and the 403 handler (`SecurityErrors`) all read it with the same
`CorrelationFilter.current()` (`missing` would mean the filter did not run); none of them mints an id
any more (the Lab 4 `CorrelationId` class is gone).

| Place                                                  | Value                     |
|--------------------------------------------------------|---------------------------|
| request header `X-Correlation-Id`, when clean          | `move-4421`               |
| response header `X-Correlation-Id`                     | `move-4421`               |
| 400, 401, 403, 404, 409, 422, 503 body `correlationId` | `move-4421`               |
| outbound `POST /settlements` header                    | `move-4421`               |
| log line                                               | `correlationId=move-4421` |

Without a usable header the same holds with one generated UUID.

### Signals: logs and metrics

```yaml
logging:
  pattern:
    level: "%5p correlationId=%X{correlationId:-}"
```

Every line inside a request carries the id; a line outside a request (startup) prints an empty
`correlationId=`. The line of a failed settlement, from a real run:

```text
INFO correlationId=move-4423 ... MoveOrderService : move order MO-2026-0001 (5eed0001-2026-4000-8000-000000000001) stays IN_PROGRESS: settlement failed, downstream 503
```

Ids and statuses only: no title, no name, no IIN, no phone, no password, no `Bearer` and no token
(`SettleBeforeCompleteTest` checks the captured log). The Lab 2 startup demo no longer prints the
title either.

Metrics are in-process: Boot's `RestClient.Builder` records `http.client.requests` for every call to
the provider. They are not published over HTTP: `exposure.include` is still `health, info`, and
`GET /actuator/metrics` is **404**.

### Tests

| Test | What it locks |
|---|---|
| `PaymentsClientSocketTest` | no Spring, a JDK `HttpServer` on `127.0.0.1`: a handler that sleeps 1s against a 200ms client is `DownstreamUnavailable`, and we gave up well before 1s; a fast 503 with the 2s timeout is unavailable and the provider counted **1** request; 429/500/502/503/504 unavailable, 400/401/404/409/422 rejected, each with one request; connection refused is unavailable; 200/201/204 are done; the POST carries `/settlements`, JSON with the number and the MDC's `X-Correlation-Id` |
| `CorrelationFilterTest` | `@WebMvcTest` with `CorrelationFilter` and `SecurityConfig`: `move-4421` comes back on a 201 and a 400; no header, a blank header, 65 characters or a space give one UUID that is the same in the header and the body; 64 characters are kept; the 401 and 403 bodies use the filter's id; 503 `DOWNSTREAM` and 422 `DOWNSTREAM_REJECTED` bodies; the MDC is empty after the request |
| `SettleBeforeCompleteTest` | the whole app on PostgreSQL, real logins, the provider on a real socket: 201 → 200 and `COMPLETED`, the provider got the caller's `X-Correlation-Id`; complete twice → one POST; 503 → 503 `DOWNSTREAM`, row `IN_PROGRESS`, one POST, the log line has `correlationId=` and no title or token; a 3s provider against the 2s yaml → 503, row `IN_PROGRESS`; 400 → 422, row `IN_PROGRESS`, one POST; after a 503 a new click settles; `REQUESTED` (409) and a dispatcher (403) send **no** POST; the contract lists 422 and 503 on complete |
| `CompleteMoveOrderTest` | the service with a mocked port: settle once on success; unavailable and rejected leave `IN_PROGRESS`; already `COMPLETED` is returned without a second settle; no call for a dispatcher, an anonymous caller or a refused transition |

### Try it

The dev profile expects the provider on `localhost:9090`. Nothing there means every complete is a 503,
which is the point. A throw-away provider for the laptop (`provider.py`, not part of the repository:
it prints what it got and answers the status you give):

```python
import sys
from http.server import BaseHTTPRequestHandler, HTTPServer
STATUS = int(sys.argv[1]) if len(sys.argv) > 1 else 201
class Provider(BaseHTTPRequestHandler):
    def do_POST(self):
        body = self.rfile.read(int(self.headers.get("Content-Length", 0)))
        print(self.path, self.headers.get("X-Correlation-Id"), body.decode(), "->", STATUS, flush=True)
        self.send_response(STATUS); self.send_header("Content-Length", "0"); self.end_headers()
HTTPServer(("127.0.0.1", 9090), Provider).serve_forever()
```

```bash
python3 provider.py 201    # or 503, or 400
```

A real run (`java -jar target/move-order-tracker-0.6.0-SNAPSHOT.jar`, dev profile; before the 503 run
the demo order was put back to `IN_PROGRESS`):

```text
# provider answers 201
$ curl -i -X POST localhost:8080/api/v1/move-orders/5eed0001-.../complete -H "Authorization: Bearer $NURLAN" -H 'X-Correlation-Id: move-4421'
HTTP/1.1 200
X-Correlation-Id: move-4421
{"id":"5eed0001-...","businessKey":"MO-2026-0001","status":"COMPLETED","title":"Office move: Abay 10 -> Dostyk 5 (dev demo)"}

# the same call again: 200, and the provider sees nothing new
$ curl -i -X POST .../complete -H "Authorization: Bearer $NURLAN" -H 'X-Correlation-Id: move-4422'
HTTP/1.1 200
{"id":"5eed0001-...","businessKey":"MO-2026-0001","status":"COMPLETED",...}

# provider answers 503
$ curl -i -X POST .../complete -H "Authorization: Bearer $NURLAN" -H 'X-Correlation-Id: move-4423'
HTTP/1.1 503
{"code":"DOWNSTREAM","message":"downstream unavailable","correlationId":"move-4423"}

# provider answers 400
$ curl -i -X POST .../complete -H "Authorization: Bearer $NURLAN" -H 'X-Correlation-Id: move-4424'
HTTP/1.1 422
{"code":"DOWNSTREAM_REJECTED","message":"downstream rejected the request","correlationId":"move-4424"}

# provider stopped
$ curl -i -X POST .../complete -H "Authorization: Bearer $NURLAN" -H 'X-Correlation-Id: move-4425'
HTTP/1.1 503
{"code":"DOWNSTREAM","message":"downstream unavailable","correlationId":"move-4425"}

$ psql -h localhost -U css -d css -c "SELECT business_key, status FROM move_order WHERE id = '5eed0001-...'"
 MO-2026-0001 | IN_PROGRESS
```

What the provider printed (one line per POST, none for the repeat, none while it was stopped):

```text
/settlements move-4421 {"orderNumber":"MO-2026-0001"} -> 201
/settlements move-4423 {"orderNumber":"MO-2026-0001"} -> 503
/settlements move-4424 {"orderNumber":"MO-2026-0001"} -> 400
```

## Storage

Move orders live in PostgreSQL, in a table written by hand. Since midterm 2 that Lab 3 file is the first
Flyway migration, [`V1__move_order.sql`](move-order-app/src/main/resources/db/migration/V1__move_order.sql), and V2..V5
add to it (see [Schema: Flyway](#schema-flyway)). Since the final a new row is inserted and counted
through JPA (see [JPA next to JDBC](#jpa-next-to-jdbc)); every other query is plain JDBC.

```sql
CREATE TABLE move_order (
  id            uuid PRIMARY KEY,
  business_key  text NOT NULL UNIQUE,
  status        text NOT NULL,
  title         text NOT NULL,
  deposit_paid  boolean NOT NULL DEFAULT false,
  created_at    timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT move_order_status_known
    CHECK (status IN ('REQUESTED', 'SCHEDULED', 'IN_PROGRESS', 'COMPLETED'))
);
```

| Column         | Domain                   | Why it is here                                                  |
|----------------|--------------------------|-----------------------------------------------------------------|
| `id`           | `MoveOrderId` (UUID)     | surrogate key; future foreign keys point here                   |
| `business_key` | `MoveOrderNumber`        | `MO-2026-0042`; `UNIQUE`, so a retry cannot store it twice      |
| `status`       | `MoveOrderStatus`        | text, but only the four statuses of the README (`CHECK`)        |
| `title`        | `MoveOrder.title`        | the human sentence about the move                               |
| `deposit_paid` | `MoveOrder.depositPaid`  | a fact about money for `DepositRequiredRule`, not a status      |
| `created_at`   | —                        | the database clock, set even if Java forgets                    |

`UNIQUE` alone lets many `NULL`s in; `NOT NULL` closes that. Blank strings are rejected in Java
(`MoveOrderNumber`, `MoveOrder`). The number is not the primary key: if its format changes,
no foreign key has to move.

Java keeps the transitions (`MoveOrderPolicy`, rules). SQL keeps the row honest: a known status,
one order per number, no missing title or number.

### Two transactions, two counts

| Test (`MoveOrderStorageTest`) | What happens                                                                         | Count |
|-------------------------------|--------------------------------------------------------------------------------------|-------|
| `secondStatementRollsBack`    | `insertTwice`: **one** transaction, two `INSERT`s of `MO-2026-0042`, the second fails | **0** |
| `secondRequestKeepsTheFirst`  | two `register` calls, one transaction **each**; the first commits, the second fails  | **1** |

A duplicate number arrives from the driver as SQLState `23505`, which Spring turns into
`DuplicateKeyException` (a `DataIntegrityViolationException`). `MoveOrderJdbc` catches it and
**rethrows** our unchecked `DuplicateMoveOrder`. It never returns normally after a duplicate:
that would commit the first `INSERT` of `insertTwice`.

`@Transactional` is on `MoveOrderService`, not on a policy and not on the test. The test reads
each count outside the transaction under test, so it sees only what was really committed.
Before every test it empties the tables (`TestDatabase.clean`; since midterm 2 Flyway owns the schema), so it starts from no rows.

### Rollback, proved in psql first

```text
css=> BEGIN;
css=*> INSERT INTO move_order (id, business_key, status, title)
         VALUES ('11111111-1111-1111-1111-111111111111',
                 'MO-2026-0042', 'REQUESTED', '2-room flat: Abay 10 -> Dostyk 5');
INSERT 0 1
css=*> INSERT INTO move_order (id, business_key, status, title)
         VALUES ('22222222-2222-2222-2222-222222222222',
                 'MO-2026-0042', 'REQUESTED', 'Same flat, sent again');
ERROR:  duplicate key value violates unique constraint "move_order_business_key_key"
DETAIL:  Key (business_key)=(MO-2026-0042) already exists.
css=!> ROLLBACK;
css=> SELECT count(*) FROM move_order WHERE business_key = 'MO-2026-0042';
 count
-------
     0

css=> INSERT INTO move_order (id, business_key, status, title)
      VALUES ('33333333-3333-3333-3333-333333333333', 'MO-2026-0043', 'LOST', 'Office move');
ERROR:  new row for relation "move_order" violates check constraint "move_order_status_known"
```

### Where the code lives

| Package       | What                                                                                            |
|---------------|-------------------------------------------------------------------------------------------------|
| `domain`      | `MoveOrderId`, `MoveOrderNumber`, `MoveOrderStatus`, `MoveOrderPolicy`, rules, `DuplicateMoveOrder`; no JDBC, no Spring (module `move-order-domain`) |
| `persistence` | `MoveOrderEntity` (`@Entity`) and `MoveOrderRepository` (JPA): insert and count; `MoveOrderJdbc` (`@Repository`): `findById`, `findByNumber` with `JdbcTemplate` and `?`; status ↔ text mapping |
| `config`      | `MoveOrderService` (`@Service`, `@Transactional` on `register` and `insertTwice`, read-only `count`); duplicate key (`23505`) → `DuplicateMoveOrder`; DataSource from `application-dev.yaml` |

The repository maps `MoveOrderStatus` to the text column and back with an explicit `switch`.
Text that is not one of the four statuses throws `IllegalStateException`; it never becomes a new status.

## REST API

Another team never opens our code. They get a URL, a JSON body and a status code.

| Call                                    | Meaning                                                      |
|-----------------------------------------|--------------------------------------------------------------|
| `POST /api/v1/move-orders`              | register one new move order; it starts in `REQUESTED`         |
| `GET /api/v1/move-orders/{id}`          | read it; `{id}` is the UUID from Lab 3, not `MO-2026-0042`    |
| `POST /api/v1/move-orders/{id}/complete`| Lab 5: the locked action, `IN_PROGRESS -> COMPLETED`, `MANAGER` only |
| `POST /api/v1/auth/login`, `GET /api/me`| Lab 5: get a token; who am I                                  |

The version is in the path (`/api/v1`). No `PUT`, `PATCH`, `DELETE` or list.
Since Lab 5 every call except the login needs `Authorization: Bearer <token>`:
see [Who may do what](#who-may-do-what-lab-5).

**Request** (`Content-Type: application/json`): both fields required, title at most 120 characters.

```json
{"businessKey": "MO-2026-0042", "title": "2-room flat: Abay 10 -> Dostyk 5"}
```

**Response** (`201 Created`, `Location: .../api/v1/move-orders/{id}`, and the same body on `GET`):

```json
{"id": "346d2437-0f31-4a46-b821-a6c40d74881e", "businessKey": "MO-2026-0042",
 "status": "REQUESTED", "title": "2-room flat: Abay 10 -> Dostyk 5"}
```

`status` is the same token the `CHECK` constraint stores. The response is its own record
(`MoveOrderResponse`): the domain `MoveOrder` and the table never reach Jackson.

### Outcomes

| Situation                                                    | Status | `code`               |
|--------------------------------------------------------------|--------|----------------------|
| order registered                                             | 201    | (body is the order)  |
| `title` or `businessKey` blank, or `title` longer than 120   | 400    | `VALIDATION`         |
| path id is not a UUID, or the body is not JSON               | 400    | `VALIDATION`         |
| no token, or a bad / expired / foreign token (Lab 5)         | 401    | `UNAUTHENTICATED`    |
| a valid token whose role may not do this (Lab 5)             | 403    | `FORBIDDEN`          |
| UUID parses and no order has it                              | 404    | `NOT_FOUND`          |
| business key already stored (the first order stays)          | 409    | `DUPLICATE`          |
| the status table refuses the change, e.g. completing a `REQUESTED` order (Lab 5) | 409 | `INVALID_TRANSITION` |
| complete: the payment provider refused the settlement (Lab 6) | 422 | `DOWNSTREAM_REJECTED` |
| complete: the payment provider timed out or answered 429 / 5xx (Lab 6) | 503 | `DOWNSTREAM` |
| `Content-Type` is not `application/json`                     | 415    | `UNSUPPORTED`        |
| a path we do not serve / a method we do not allow            | 404 / 405 | `NOT_FOUND` / `METHOD_NOT_ALLOWED` |
| a bug nobody mapped                                          | 500    | `INTERNAL`           |

Every failure has the same body, and only these three fields: no stack trace, no exception class.

```json
{"code": "DUPLICATE", "message": "duplicate move order: MO-2026-0042", "correlationId": "demo-1"}
```

`correlationId` repeats the caller's `X-Correlation-Id` header; if the header is missing or blank,
a new UUID is minted. A 500 logs the exception with that id and says only `unexpected error`.
Since Lab 6 the id is chosen once, by `CorrelationFilter`, before security: see [One correlation id](#one-correlation-id).

Who decides what:

- `MoveOrderController` (`handler`) picks 201 and builds `Location`. It calls the Lab 3
  `MoveOrderService.register` and the new `get`; it has no SQL and no business rules.
- `CreateMoveOrderRequest` carries `@NotBlank` / `@Size(max = 120)`. `@Valid` runs them before the
  controller method, so on a 400 the service is never called.
- `ApiErrorAdvice` (`@RestControllerAdvice`) is the one place that maps exceptions to 400 / 404 / 409 /
  415 / 500 (and, since Lab 6, 422 / 503). The domain exceptions `MoveOrderNotFound` and `DuplicateMoveOrder` know nothing about HTTP.

### Real calls (`mvn spring-boot:run`)

```text
$ curl -i -X POST localhost:8080/api/v1/move-orders -H 'Content-Type: application/json' \
       -d '{"businessKey":"MO-2026-0042","title":"2-room flat: Abay 10 -> Dostyk 5"}'
HTTP/1.1 201
Location: http://localhost:8080/api/v1/move-orders/346d2437-0f31-4a46-b821-a6c40d74881e
{"id":"346d2437-...","businessKey":"MO-2026-0042","status":"REQUESTED","title":"2-room flat: Abay 10 -> Dostyk 5"}

$ curl -i -X POST ... -H 'X-Correlation-Id: demo-1' -d '{"businessKey":"MO-2026-0042","title":"Again"}'
HTTP/1.1 409
{"code":"DUPLICATE","message":"duplicate move order: MO-2026-0042","correlationId":"demo-1"}

$ curl -i -X POST ... -d '{"businessKey":"","title":"  "}'
HTTP/1.1 400
{"code":"VALIDATION","message":"businessKey must not be blank; title must not be blank","correlationId":"5a84762b-..."}

$ curl -i localhost:8080/api/v1/move-orders/MO-2026-0042
HTTP/1.1 400
{"code":"VALIDATION","message":"id must be a UUID","correlationId":"ab277773-..."}

$ curl -i localhost:8080/api/v1/move-orders/11111111-1111-1111-1111-111111111111
HTTP/1.1 404
{"code":"NOT_FOUND","message":"move order not found: 11111111-1111-1111-1111-111111111111","correlationId":"1c8121ab-..."}

$ psql -h localhost -U css -d css -c "SELECT count(*) FROM move_order WHERE business_key = 'MO-2026-0042'"
 count
-------
     1
```

### Contract

`/swagger-ui.html` shows the operations; `/v3/api-docs` is the OpenAPI spec (springdoc). It lists
`201`, `400`, `409` (and `415`) on create, `200`, `404` (and `400`) on get, both request fields as
required, and the response fields `id`, `businessKey`, `status`, `title`.

Compatibility: adding an optional field or clearer message text stays on `/api/v1`. Renaming `title`,
turning 201 into 200 or a status token into a number would be `/api/v2`, with v1 left alone.

### Tests

| Test                      | What it proves                                                                                |
|---------------------------|-----------------------------------------------------------------------------------------------|
| `MoveOrderControllerTest` | `@WebMvcTest` slice, service mocked, no database: 201 + `Location`, the five bodies (four 400s, title of 120 is 201), 404, 409, UUID in path, not JSON, 415, correlation id echoed and minted, 500 without internals |
| `MoveOrderApiTest`        | the whole app on PostgreSQL: `Location` can be read back; a second `POST` of the same key is 409 and the count stays **1**; a 400 stores nothing |

## Who may do what (Lab 5)

Until Lab 4 anyone on the network could create and read any move order, and nothing could say who
did it. Now a caller logs in once with a password, gets a signed JWT for 15 minutes, and shows it as
`Authorization: Bearer <token>` on every call. **Authentication** ("who are you?") fails as **401**.
**Authorization** ("may you do this?") fails as **403**.

### Roles and the locked action

| Role         | Who in the company                     | May do                                                      |
|--------------|----------------------------------------|-------------------------------------------------------------|
| `DISPATCHER` | junior: takes calls, books the orders  | register move orders, read them                             |
| `MANAGER`    | senior: signs off the money            | everything a dispatcher does, and **complete** a move       |

The locked action is the most expensive move of Lab 1: `IN_PROGRESS -> COMPLETED`. A completed
order is closed and billed, the crew is paid, and Lab 1 forbids reopening it. So only a manager may do it.

### Rules table

This is the filter chain, top to bottom; the first matching row wins. The tests lock every row.

| Action                                              | `DISPATCHER` | `MANAGER` | No token |
|-----------------------------------------------------|--------------|-----------|----------|
| `POST /api/v1/auth/login`                           | anyone       | anyone    | allowed  |
| `GET /actuator/**`: health and info answer (info is the product name from Lab 4); every other actuator path is not exposed, so it is **404** (Lab 6) | anyone | anyone | allowed |
| the auth page: `/`, `/index.html`, `/app.css`, `/app.js` | anyone  | anyone    | allowed  |
| springdoc: `/swagger-ui.html`, `/swagger-ui/**`, `/v3/api-docs/**` | anyone | anyone | allowed |
| **Complete a move order**: `POST /api/v1/move-orders/{id}/complete` | **403** | yes | 401 |
| Create and read move orders: `/api/v1/**`           | yes          | yes       | 401      |
| `GET /api/me`                                       | yes          | yes       | 401      |
| Anything else (`POST /actuator/shutdown`, `/login`, `/internal/...`) | 403 | 403 | 401 |

The complete row is above `/api/v1/**` on purpose: the other way round, a dispatcher would match
the wide rule first and complete orders. The last row is `denyAll()`, not `authenticated()`:
an endpoint someone adds next month without a rule is closed, not open to every user.

### Dev users

`@Profile("dev")`, an `InMemoryUserDetailsManager` built in `UsersConfig` from `app.dev.users` in
`application-dev.yaml`. `User.roles(...)` stores `ROLE_DISPATCHER` / `ROLE_MANAGER`.

| Username | Password (classroom, dev only) | Role         |
|----------|--------------------------------|--------------|
| `aliya`  | `dispatcher-dev`               | `DISPATCHER` |
| `nurlan` | `manager-dev`                  | `MANAGER`    |

The user store holds only BCrypt hashes (`{bcrypt}$2a$10$...`, from
`PasswordEncoderFactories.createDelegatingPasswordEncoder()`); there is no `{noop}`. Production has
no users at all: no `UserDetailsService` bean, so every login there is a 401. No user table and no
migration in this lab.

### The token

`POST /api/v1/auth/login` with `{"username": "...", "password": "..."}` (both `@NotBlank`).
`AuthenticationManager` (a `DaoAuthenticationProvider`) checks the name and the hash; `TokenService`
signs the token with `JwtEncoder`.

| Login                       | Status | Body                                            |
|-----------------------------|--------|-------------------------------------------------|
| known user, right password  | 200    | `{"accessToken": "eyJ...", "tokenType": "Bearer", "expiresIn": 900}` |
| unknown user                | 401    | `UNAUTHENTICATED`, `bad username or password`   |
| known user, wrong password  | 401    | the same message                                |
| blank username or password  | 400    | `VALIDATION`, the field names                   |

One message for both 401 rows: a different text for "no such user" would tell an attacker which
names exist. The password is not in the response, not in the token, and not in a log line
(`LoginRequest.toString()` hides it; `AuthFlowTest` checks the captured log).

A token is `header.payload.signature`. Header and payload are only base64url, so anyone can read them:

```text
header:  {"alg":"HS256"}
payload: {"iss":"move-orders","sub":"aliya","exp":1795262938,"iat":1795262038,"roles":["DISPATCHER"]}
```

| Claim   | Value          | Meaning                                                              |
|---------|----------------|----------------------------------------------------------------------|
| `alg`   | `HS256`        | signed with our secret, HMAC-SHA256                                  |
| `iss`   | `move-orders`  | our product; the decoder rejects any other issuer (`helpdesk` is a 401 here) |
| `sub`   | `aliya`        | whose token it is; `Authentication.getName()`                        |
| `roles` | `["DISPATCHER"]` | role names **without** `ROLE_`; the converter adds the prefix      |
| `iat` / `exp` | 15 minutes apart | a stolen token dies quickly; then the client logs in again    |

No password, no phone, no IIN in the payload. Log out = the client drops the token; it cannot be
cancelled before `exp`, which is why it lives 15 minutes and not a day.

### The secret

| File                    | `app.jwt.secret`                                                     |
|-------------------------|----------------------------------------------------------------------|
| `application.yaml`      | none                                                                 |
| `application-dev.yaml`  | a classroom value of 52 characters, not a production secret         |
| `application-prod.yaml` | `${CSS_JWT_SECRET}`, no default                                      |

`JwtProperties` refuses a secret shorter than 32 bytes (256 bits, what HS256 needs), so `secret`
stops the application at startup, and so does a missing `CSS_JWT_SECRET`. A grep of `src/main/java`
for the dev secret finds nothing (`JwtSecretTest` does that grep). Whoever knows the secret can sign
a token for any user with any role, so it never goes to git for prod.

`JwtConfig` turns it into one `SecretKey` and two beans: `JwtEncoder` signs at login, `JwtDecoder`
checks every other request: HS256 signature, `exp` present and not passed, `iss` is `move-orders`.

### The filter chain

`SecurityConfig`: the rules table above, plus

- `oauth2ResourceServer().jwt()`: the credential is `Authorization: Bearer`. Not a cookie, not Basic.
- `JwtAuthenticationConverter`: roles are in the `roles` claim and need the `ROLE_` prefix
  (`hasRole("MANAGER")` looks for `ROLE_MANAGER`; without the prefix every manager would get 403).
- CSRF off (there is no cookie to protect), session `STATELESS`, `formLogin`, `httpBasic` and
  `logout` disabled. Spring's "Please sign in" page does not exist here.
- `SecurityErrors` is both the authentication entry point and the access-denied handler. 401 and
  403 happen in the filters, before any controller, so `@RestControllerAdvice` never sees them; this
  class writes our Lab 4 error record instead of an empty body.

| Check, in order                         | Fails as                                       |
|-----------------------------------------|------------------------------------------------|
| no `Authorization: Bearer`              | 401 `UNAUTHENTICATED` `valid token required`   |
| not three base64url pieces (`Bearer hello`) | 401                                        |
| signature is not our secret (an edited role, another secret) | 401                       |
| expired, or `iss` is not `move-orders`  | 401                                            |
| role is not allowed                     | 403 `FORBIDDEN` `not allowed for your role`    |

Every body is still `code`, `message`, `correlationId`. Since Lab 6 the id comes from
`CorrelationFilter`, which runs before this chain; the 401 and 403 bodies read it from the MDC.

### The locked action

`POST /api/v1/move-orders/{id}/complete`. The path id is the UUID. There is no request body: the
controller takes `Authentication` and passes `getName()` into `MoveOrderService.complete(id, actor)`.
An `actor` or `role` field in JSON is ignored; the caller does not get to type the role.

The service method carries `@PreAuthorize("hasRole('MANAGER')")` (`@EnableMethodSecurity` on
`SecurityConfig`): the second lock, with the same role as the URL rule (both read `Roles.MANAGER`).
Inside one transaction it reads the row `FOR UPDATE`, asks the Lab 2 rules, writes the new status and
logs who did it. The domain policy stays plain Java: `TransitionNotAllowed` is a plain
`IllegalStateException`, with no `org.springframework` import.

| Call                                       | What happens                                                         |
|--------------------------------------------|----------------------------------------------------------------------|
| `DISPATCHER`                               | 403. The service method is not called. The row is unchanged.         |
| `MANAGER`, order is `IN_PROGRESS`          | the provider settles it (Lab 6), then 200, `"status": "COMPLETED"`. Log: `... IN_PROGRESS -> COMPLETED by nurlan`, no token in it. |
| `MANAGER`, order is `REQUESTED` or `SCHEDULED` | 409 `INVALID_TRANSITION`. The row does not change; the provider is not called. |
| `MANAGER`, order is already `COMPLETED`    | Lab 6: 200 with the order as it is, no second settlement (Lab 5 answered 409 here) |
| `MANAGER`, the provider fails (Lab 6)      | 503 `DOWNSTREAM` or 422 `DOWNSTREAM_REJECTED`; the row stays `IN_PROGRESS` |
| `MANAGER`, no such id                      | 404 `NOT_FOUND`                                                      |
| no token                                   | 401. The service method is not called.                               |

A new order is `REQUESTED`, and Lab 1 only lets `IN_PROGRESS` be completed. So the dev profile
also runs [`db/dev/afterMigrate.sql`](move-order-app/src/main/resources/db/dev/afterMigrate.sql) (until midterm 2:
`db/dev-data.sql`): the demo order `MO-2026-0001` (id `5eed0001-2026-4000-8000-000000000001`) is put back
to `IN_PROGRESS` on every start, next to the other demo orders and crews. Prod does not run this file.

### `GET /api/me`

The `Authentication` the filter put into the security context for this request, nothing from a body:

```json
{"username": "aliya", "authorities": ["ROLE_DISPATCHER"]}
```

### The auth page

Since midterm 2 the page is the whole back office (see [What it does now](#what-it-does-now)); the
sign-in, the token in one variable, the 403 for `aliya`, the countdown, the log out and the request log
below work the same way, now on the order card.

`http://localhost:8080/` is our own page, served by the same Spring Boot process from
[`move-order-app/src/main/resources/static/`](move-order-app/src/main/resources/static/) (`index.html`, `app.css`, `app.js`;
no framework, no second dev server, so no CORS bean is needed).

Since the final the page speaks to a customer, not to a developer (the teacher's remark at the midterm
defense): no `HTTP 200`, no error codes, no API paths and no correlation ids in the messages. A message
says what happened in a sentence. A declined payment or a server-side problem also shows **"Reference for
support: …"**, which is the request's `X-Correlation-Id`: the customer reads it to support, and support
finds the same id in the server log. The technical side is folded away at the bottom, in *Technical log (for support)*: each request with
its method, path, HTTP status, "token sent" or "not sent" (never the token) and its id.

- Before login: the product name, the two roles, and the sign-in form. The two dev users are shown only
  when the page is opened on `localhost` (they exist only in the dev profile); on the server the sign-in
  stands alone.
- Login form (`type="password"`): `POST /api/v1/auth/login` with `Content-Type: application/json`.
  A wrong password shows "Wrong username or password" and keeps the form.
- After login: the username and role from `GET /api/me`, `expiresIn` (15 min) and a countdown.
  The token is kept in one JavaScript variable only: not in the URL, not in `localStorage`, not on the page.
- Complete: as `aliya` it shows "You do not have permission for this" (the server's 403), reads the order
  again and it is still *In progress*. As `nurlan` it shows "Payment settled, the move is completed" (with a
  provider); a second click settles nothing. With no provider it shows "The payment provider did not answer
  in time" (the server's 503 `DOWNSTREAM`), and the order stays *In progress*.
- Log out drops the variable, then calls `GET /api/me` **without** a token: the server answers **401**, and
  the page says "You are signed out. The old session no longer works". The technical log shows that
  call: `GET /api/me`, 401, token not sent.
- The page never shows a stack trace: only the sentence from our error record (`message`) or its own.

| Step in the browser                                     | Result on the page                       | Server answer (technical log) |
|---------------------------------------------------------|------------------------------------------|-------------------------------|
| open `/`                                                | Move Order Tracker, not a Spring login   | |
| sign in as `aliya` with a wrong password                | "Wrong username or password", form still there | 401 |
| sign in as `aliya` / `dispatcher-dev`                   | `aliya`, `DISPATCHER`, no raw JWT        | 200 |
| an *In progress* order, Complete                        | "You do not have permission for this", still *In progress* | 403 |
| Log out, sign in as `nurlan` / `manager-dev`, Complete   | "Payment settled, the move is completed" (provider up); "The payment provider did not answer in time", still *In progress* (provider down) | 200; 503 |
| Log out                                                 | "You are signed out"                     | `GET /api/me` 401 |

### Real calls (`mvn spring-boot:run`)

```text
$ curl -i -X POST localhost:8080/api/v1/auth/login -H 'Content-Type: application/json' \
       -d '{"username":"aliya","password":"dispatcher-dev"}'
HTTP/1.1 200
{"accessToken":"eyJhbGciOiJIUzI1NiJ9...","tokenType":"Bearer","expiresIn":900}

$ curl -i -X POST .../auth/login -H 'X-Correlation-Id: demo-1' -d '{"username":"aliya","password":"wrong"}'
HTTP/1.1 401
{"code":"UNAUTHENTICATED","message":"bad username or password","correlationId":"demo-1"}

$ curl -i -X POST .../auth/login -H 'X-Correlation-Id: demo-2' -d '{"username":"ghost","password":"wrong"}'
HTTP/1.1 401
{"code":"UNAUTHENTICATED","message":"bad username or password","correlationId":"demo-2"}

$ curl -i localhost:8080/api/v1/move-orders/5eed0001-2026-4000-8000-000000000001 -H 'X-Correlation-Id: demo-3'
HTTP/1.1 401
WWW-Authenticate: Bearer
{"code":"UNAUTHENTICATED","message":"valid token required","correlationId":"demo-3"}

$ curl -i localhost:8080/api/me -H "Authorization: Bearer $ALIYA"
HTTP/1.1 200
{"username":"aliya","authorities":["ROLE_DISPATCHER"]}

$ curl -i localhost:8080/api/v1/move-orders/5eed0001-... -H "Authorization: Bearer $ALIYA"
HTTP/1.1 200
{"id":"5eed0001-...","businessKey":"MO-2026-0001","status":"IN_PROGRESS","title":"Office move: Abay 10 -> Dostyk 5 (dev demo)"}

$ curl -i -X POST localhost:8080/api/v1/move-orders/5eed0001-.../complete -H "Authorization: Bearer $ALIYA" -H 'X-Correlation-Id: demo-4'
HTTP/1.1 403
{"code":"FORBIDDEN","message":"not allowed for your role","correlationId":"demo-4"}

$ curl -i -X POST localhost:8080/api/v1/move-orders/5eed0001-.../complete -H "Authorization: Bearer $NURLAN"
HTTP/1.1 200
{"id":"5eed0001-...","businessKey":"MO-2026-0001","status":"COMPLETED","title":"Office move: Abay 10 -> Dostyk 5 (dev demo)"}

$ curl -i -X POST localhost:8080/api/v1/move-orders/5eed0001-.../complete -H "Authorization: Bearer $NURLAN" -H 'X-Correlation-Id: demo-5'
HTTP/1.1 409     (Lab 5; since Lab 6 this repeat is 200 and settles nothing: see Downstream)
{"code":"INVALID_TRANSITION","message":"Move order cannot go from COMPLETED to COMPLETED","correlationId":"demo-5"}

$ curl -i localhost:8080/api/me -H 'Authorization: Bearer hello' -H 'X-Correlation-Id: demo-6'
HTTP/1.1 401
{"code":"UNAUTHENTICATED","message":"valid token required","correlationId":"demo-6"}

$ curl -i localhost:8080/actuator/env -H "Authorization: Bearer $NURLAN" -H 'X-Correlation-Id: demo-7'
HTTP/1.1 403     (Lab 5; since Lab 6 every role, and no token, get 404 here)
{"code":"FORBIDDEN","message":"not allowed for your role","correlationId":"demo-7"}
```

The log of the same run (the token never appears in it):

```text
INFO correlationId=demo-4 ... SecurityErrors   : 403 POST /api/v1/move-orders/5eed0001-.../complete for aliya
INFO correlationId=6f1c...  ... MoveOrderService : move order MO-2026-0001 (5eed0001-...) IN_PROGRESS -> COMPLETED by nurlan
```

### Contract

`/swagger-ui.html` opens without a token and has an **Authorize** button (`bearer-jwt` scheme):
paste the `accessToken` from the login. The statuses are named: login `200`, `400`, `401`; complete
`200`, `401`, `403` (and `400`, `404`, `409`, and since Lab 6 `422`, `503`); `GET /api/me` `200`, `401`;
create and read add `401`.

### Tests

| Test                    | What it proves                                                                                   |
|-------------------------|--------------------------------------------------------------------------------------------------|
| `MoveOrderSecurityTest` | `@WebMvcTest` with the real `SecurityConfig`, service and `JwtDecoder` mocked, `jwt()` as the token: no token is 401 `UNAUTHENTICATED` and the service is not called; `DISPATCHER` on complete is 403 `FORBIDDEN` and the service is not called (also with `"role":"MANAGER"` in the body); `MANAGER` completes and the actor is the token's `sub`; a policy refusal is 409; both roles read; a token without our roles is 403; `/api/me` returns the token's user; `/actuator/health` (the real endpoint) is 200 without a token; anything else is 401 / 403 |
| `TokenServiceTest`      | no web layer: `TokenService` signs with a 32-byte test secret, `JwtConfig`'s decoder reads it back: `sub`, `roles` without `ROLE_`, `exp` in the future, HS256, `iss`, exactly 15 minutes, only five claims; another secret, an edited payload, another issuer, an expired token and a token without `exp` are rejected |
| `JwtSecretTest`         | `secret` and a missing secret fail at startup, 32 characters start; dev secret 32+ in yaml, prod is `${CSS_JWT_SECRET}`, none in `application.yaml`; no dev secret and no `{noop}` in `src/main/java` |
| `AuthFlowTest`          | whole app on PostgreSQL, real logins: token response and payload, one 401 for both bad logins, 400 for blanks, no password in the log; `/api/me`; dispatcher 403 and the row stays; manager 200 and the row is `COMPLETED`, the log names him and not the token; twice is 200 and settles once (Lab 6; it was 409); a `REQUESTED` order is 409; Lab 4 201 / 200 / 409 / 400 / 404 with a real token; `Bearer hello`, an edited role, an expired token, another issuer and Basic are 401; health, page, springdoc open; the contract lists 401 and 403 |
| `CompleteMoveOrderTest` | the second lock without HTTP: `@PreAuthorize` stops a dispatcher and an anonymous caller before the method runs; a manager writes `COMPLETED`; the policy still refuses `REQUESTED`; the dev seed (`db/dev/afterMigrate.sql`) resets the demo order |
| `MoveOrderControllerTest` | the Lab 4 slice, now with the chain and a dispatcher's `jwt()` on every call: 201, the 400s (service not called), 404, 409, 415, 500 as before; no token is 401, not 201 |
| `MoveOrderApiTest`      | Lab 4 on PostgreSQL with a token: `Location` readable, 409 keeps one row, a 400 stores nothing       |
| `DevProfileTest` / `ProdProfileTest` | dev: two users, one role each, `{bcrypt}` hashes that match; prod: secret from `CSS_JWT_SECRET`, no users, a login fails |
| `ActuatorTest`          | health and info open; since Lab 6 `env`, `beans`, `heapdump`, `configprops`, `metrics` are 404 with or without a token; `POST shutdown` is 401 |

## Configuration, profiles, health

Nothing that changes between a laptop and a server is written in Java. A grep of
`move-order-app/src/main/java` for `jdbc:postgresql` or `http://` finds nothing.

| File                     | Holds                                                                                      |
|--------------------------|--------------------------------------------------------------------------------------------|
| `application.yaml`       | what every run shares: `server.port: ${PORT:8080}`, `spring.profiles.default: dev`, the error-leak settings, the log pattern with `correlationId=`, actuator exposure, `info`. No URL, no password |
| `application-dev.yaml`   | the laptop: PostgreSQL `localhost:5432/css`, user and password `css` (classroom default); Flyway reads `db/migration` and `db/dev` (the demo seed); payment provider and SMS gateway `http://localhost:9090`, timeouts `2s` and `1s`; the classroom JWT secret; the two dev users |
| `application-prod.yaml`  | a server: `CSS_DB_URL`, `CSS_DB_USER`, `CSS_DB_PASSWORD`, `CSS_JWT_SECRET`, `APP_DOWNSTREAM_BASEURL` from the environment; optionally `APP_NOTIFICATIONS_BASEURL` (else the provider's address) and `CSS_BOOTSTRAP_MANAGER` with `CSS_BOOTSTRAP_PASSWORD`. No default secret, no users |

A plain `mvn spring-boot:run` uses `dev`. A server runs with `SPRING_PROFILES_ACTIVE=prod` and the
five required variables. The committed files never activate `prod`.

Since the final the shared yaml has `spring.jpa.hibernate.ddl-auto: validate` (Flyway owns the schema,
Hibernate only checks it) and `open-in-view: false`. It also has the Flyway keys (`locations`, `baseline-on-migrate`), the tariff (`app.pricing`) and the
business time zone (`app.time-zone: Asia/Almaty`, the `Clock` bean every "today" comes from).

### The payment provider's address

`app.downstream.base-url` and `app.downstream.timeout` are bound to the record `DownstreamProperties`
by `@ConfigurationProperties(prefix = "app.downstream")`. The timeout is a `Duration` (`2s`), not a
number of milliseconds. `PaymentsConfig` passes both into `PaymentsClient` (`client`), the adapter for
the Lab 3 port `DepositPayments`. Since Lab 6 they build the `RestClient` that settles orders: see [Downstream](#downstream).

### Actuator

| Call                       | Result                                                 |
|----------------------------|--------------------------------------------------------|
| `GET /actuator/health`     | **200** `{"status":"UP"}`; no details, no datasource URL, no probe groups (`probes.enabled: false`) |
| `GET /actuator/info`       | **200** `{"app":{"name":"Move Order Tracker",...}}`     |
| `GET /actuator/env`, `/beans`, `/heapdump`, `/metrics` | not exposed, so they do not exist: **404** with or without a token (Lab 6; Lab 5 answered 401 / 403) |
| `POST /actuator/shutdown`  | not exposed, and not a GET: the chain's last row, **401** / **403** |

### Tests

| Test              | What it proves                                                                          |
|-------------------|-----------------------------------------------------------------------------------------|
| `DevProfileTest`  | with `dev`, the base URL is `http://localhost:9090` and the timeout 2 seconds, the port is a `PaymentsClient`, the database is localhost `css`; other yaml binds other values. No socket to port 9090 |
| `ProdProfileTest` | with `prod`, the datasource comes from `CSS_*` variables and the base URLs from `APP_DOWNSTREAM_BASEURL` / `APP_NOTIFICATIONS_BASEURL` |
| `ActuatorTest`    | health is exactly `{"status":"UP"}`, info carries the product name, `env`, `beans`, `heapdump`, `configprops`, `metrics` are 404 (Lab 6), exposure is `health, info` |

## Delivery (Lab 6)

Another team never opens our IDE. They build the image, run it on a laptop next to their PostgreSQL,
read [`CHANGELOG.md`](CHANGELOG.md), and run `mvn -q verify`. In Lab 6 nothing was uploaded to a host: no
public URL, no registry push and no deploy job. The final adds the deploy: see
[Final: on the server](#final-on-the-server).

### The image: a JRE and one jar

[`Dockerfile`](Dockerfile) at the root, two stages:

| Stage | Base | Does |
|---|---|---|
| `build` | `maven:3.9-eclipse-temurin-21` | copies the root `pom.xml`, the two module poms and the two `src` folders (no `COPY . .`), runs `mvn -B -ntp -DskipTests -pl move-order-app -am package`. `-DskipTests` only here: Actions already ran the tests |
| run | `eclipse-temurin:21-jre-jammy` | one file, `/app/app.jar`; user `app` (uid 10001), not root; `EXPOSE 8080`; `java -XX:MaxRAMPercentage=75 -jar app.jar` |

The run stage has no Maven, no source and no password. There is no `ENV` or `ARG` for
`CSS_DB_PASSWORD` or `CSS_JWT_SECRET`: they come from `-e` at `docker run`, and the prod profile has
no default for them. [`.dockerignore`](.dockerignore) keeps `target` (of every module), `.git`, `.idea`,
`.env` and `*.md` out of the build context.

`application.yaml` has `server.port: ${PORT:8080}`. A fallback is right for a port; it would be wrong
for a password. `PORT` is not set on a laptop, so it is 8080 there; Render sets it on the server.

### Run it against PostgreSQL on the host

PostgreSQL runs on the laptop with the classroom database `css` from Lab 3. Since midterm 2 the image
migrates it itself (Flyway, V1..V5; an empty database works too) and never loads the dev demo data.
Inside the container `localhost` is the container, so the database, the provider and the SMS gateway
are `host.docker.internal`.

```bash
docker build -t move-order-tracker:local .
```

```bash
docker run --rm -p 8080:8080 --add-host=host.docker.internal:host-gateway \
  -e SPRING_PROFILES_ACTIVE=prod \
  -e CSS_DB_URL=jdbc:postgresql://host.docker.internal:5432/css \
  -e CSS_DB_USER=css \
  -e CSS_DB_PASSWORD=css \
  -e CSS_JWT_SECRET=<32+ characters, the dev secret is fine here> \
  -e APP_DOWNSTREAM_BASEURL=http://host.docker.internal:9090 \
  -e CSS_BOOTSTRAP_MANAGER=aruzhan -e CSS_BOOTSTRAP_PASSWORD=<12+ characters> \
  move-order-tracker:local
```

The same on Windows (`cmd`); Docker Desktop knows `host.docker.internal` without `--add-host`:

```text
docker run --rm -p 8080:8080 ^
  -e SPRING_PROFILES_ACTIVE=prod ^
  -e CSS_DB_URL=jdbc:postgresql://host.docker.internal:5432/css ^
  -e CSS_DB_USER=css ^
  -e CSS_DB_PASSWORD=css ^
  -e CSS_JWT_SECRET=<32+ characters, the dev secret is fine here> ^
  -e APP_DOWNSTREAM_BASEURL=http://host.docker.internal:9090 ^
  -e CSS_BOOTSTRAP_MANAGER=aruzhan -e CSS_BOOTSTRAP_PASSWORD=<12+ characters> ^
  move-order-tracker:local
```

The prod profile has no dev users: sign in as the bootstrap manager, then add staff on the *Staff* tab.
Spring binds `APP_DOWNSTREAM_BASEURL` to `app.downstream.base-url`; the SMS gateway uses the same address
unless `APP_NOTIFICATIONS_BASEURL` is set. On Linux, PostgreSQL must also listen on the Docker bridge
(`listen_addresses` and a `pg_hba.conf` line for `172.16.0.0/12`); Docker Desktop needs nothing.

### The health proof (this container, on localhost)

```text
GET http://localhost:8080/actuator/health
HTTP/1.1 200
{"status":"UP"}

GET http://localhost:8080/actuator/env
HTTP/1.1 404
{"code":"NOT_FOUND","message":"no such path","correlationId":"62ab81b2-..."}

GET http://localhost:8080/actuator/heapdump
HTTP/1.1 404

GET http://localhost:8080/actuator/metrics
HTTP/1.1 404
```

`docker image inspect` shows `User: app`; `id` inside the container is `uid=10001(app)`; `docker history`
has no password and no secret. Without `CSS_JWT_SECRET` the container stops at startup
(`APPLICATION FAILED TO START ... app.jwt.secret must be at least 32 bytes`), and the value never was in git.

### CI: GitHub Actions runs `mvn verify`, then starts the image

[`.github/workflows/ci.yml`](.github/workflows/ci.yml): on every push and every pull request, one job
`verify` on `ubuntu-latest` with a PostgreSQL 16 service (`css` / `css` / `css`, health-checked with
`pg_isready`), Temurin 21 with the Maven cache, then `mvn -B -ntp verify`. It uses the dev profile:
`application-dev.yaml` already points at `localhost:5432`, and that password exists only on the runner.
`permissions: contents: read`. No `package -DskipTests` and no secret in the file. A pull request stops
here.

Since midterm 2 a second job, `image`, runs **only after `verify` is green** (`needs: verify`), and
since the final only on a push: it builds
the Docker image of that commit, starts it with `SPRING_PROFILES_ACTIVE=prod` and settings from `-e`
only (a fresh PostgreSQL, a random JWT secret, a random bootstrap password masked in the log), and fails
unless health is `UP`, the log says `Successfully applied 5 migrations`, the bootstrap manager gets a
token and the dev user `nurlan` gets 401. That is continuous delivery up to "this exact image starts in
prod mode". Since the final a third job, `deploy`, sends a green `main` to Render: see
[From a push to the server](#from-a-push-to-the-server).

Midterm 2, commit `9b7ce51`: `verify` green (268 tests) and then `image` green (the prod container started,
migrated a fresh database, signed in the bootstrap manager and refused `nurlan`):
https://github.com/warfolame/corporate-dev/actions/runs/48963968451

A green verify on commit `b6923d2` (job `verify`: PostgreSQL 16 service, `mvn -B -ntp verify`,
`Tests run: 197, Failures: 0, Errors: 0`, `BUILD SUCCESS`):
https://github.com/warfolame/corporate-dev/actions/runs/47518586492

### Freeze

The Lab 6 freeze was lifted once, on the teacher's request to make the product bigger (see the
CHANGELOG). After the midterm 2 build was green locally and in Actions, the project is frozen again until
the week 15 defense: only a failing test, a boot error from a missing env var, the README, the diagram
and the CHANGELOG may change. No new endpoint, no new migration, no third role, no Kafka, Redis or
second service.

For the session the freeze was lifted a second time, only for what the final criteria ask for: the two
modules, JPA for the order row, the deploy job and the server, the four-row status table, `DELETE` in the
tests, the env names and the logout 401 (see the CHANGELOG). No new endpoint and no new migration.

## Package diagram

```
  static/ (index.html, app.css, app.js): the back office, same process, textContent only
        |  POST /api/v1/auth/login, GET /api/me, /api/v2/..., Authorization: Bearer, X-Correlation-Id
        v
  [ handler.CorrelationFilter (HIGHEST_PRECEDENCE): one X-Correlation-Id, into the MDC ]
        |
  [ filter chain: SecurityConfig (URL rules)  ->  401 / 403 written by handler.SecurityErrors ]
        |
  handler                         config                               persistence
  v2: OrdersV2Controller   ---->  MoveOrderService @Service  ------->  MoveOrderRepository (JPA: insert, count)
      QuotesV2Controller            @Transactional, @PreAuthorize      MoveOrderJdbc (FOR UPDATE), MoveOrderEntity
                                                                       MoveOrderEventJdbc (history)
      CrewsV2Controller    ---->  CrewService    @PreAuthorize  ---->  CrewJdbc (UNIQUE crew+day)
      ReportsV2Controller  ---->  ReportService  @PreAuthorize  ---->  ReportJdbc (aggregates)
      StaffV2Controller    ---->  StaffService   @PreAuthorize  ---->  StaffJdbc (BCrypt hashes)
      *Request / *Response        StaffBootstrap (prod's first manager)
  v1: MoveOrderController         CustomerNotifier  @TransactionalEventListener(AFTER_COMMIT)
      (deprecated, headers by     BusinessConfig (PriceCalculator, Clock Asia/Almaty)
       ApiVersionHeaders)         PricingProperties, DownstreamProperties, NotificationsProperties
  AuthController, MeController    UsersConfig (dev users + app_user), TokenService, JwtConfig
  ErrorBody, ApiErrorAdvice       PaymentsConfig, NotificationsConfig  @Bean: RestClient + timeout
        |                                 |                                  |
        |                         client: PaymentsClient  -- POST /settlements ------> payment provider
        |                                 NotificationsClient -- POST /notifications -> SMS gateway
        v                                 v                                  v
                         domain  (its own Maven module: move-order-domain)
     MoveOrder, MoveOrderId, MoveOrderNumber, MoveOrderStatus, MoveOrderPolicy, rules (chain)
     MoveDetails, Quote, QuoteLine, Tariff, PriceCalculator, Crew, CrewId, Booking, EventType, MoveOrderEvent
     MoveOrderCard, MoveOrderSearch, ResultPage, ReportSummary, StaffMember, MoveOrderChanged
     ports: DepositPayments, CustomerNotifications
     errors: DuplicateMoveOrder, MoveOrderNotFound, TransitionNotAllowed, CrewBusy, CrewUnavailable,
             CrewNotFound, DuplicateCrew, DuplicateStaff, StaffNotFound, InvalidInput,
             DownstreamUnavailable, DownstreamRejected
                (no Spring, no Spring Security, no JDBC, no HTTP, no jakarta.validation)

  PostgreSQL, schema by Flyway: move_order, crew, crew_booking, move_order_event, app_user
```

Arrows point **inward**: the outer packages use `domain`, and `domain` uses nothing else. Everything above
the domain block is the module `move-order-app`.
`domain` has no `org.springframework`, `ResponseEntity`, `jakarta.validation` or `java.sql` import.
`dto` is empty for now.

## Run

The app and the build need PostgreSQL on `localhost:5432`, database `css`, user `css`, password `css`
(the classroom laptop default in `application-dev.yaml`, not a production secret). Either:

```bash
docker compose up -d   # compose.yaml runs only PostgreSQL 16, not the application
```

or, with a local PostgreSQL, once per laptop as the `postgres` superuser:

```sql
CREATE USER css WITH PASSWORD 'css';
CREATE DATABASE css OWNER css;
```

Then:

```bash
mvn -q verify          # both modules, all tests; tests DELETE the rows (Flyway made the tables) before each case
mvn spring-boot:run    # from the root: runs move-order-app, dev profile, Flyway migrates, demo data reset, port 8080
```

Completing an order also needs the payment provider on port 9090 (see [Try it](#try-it)); without it
the answer is 503. The container: see [Delivery](#delivery-lab-6).

| URL                                         | What                         |
|---------------------------------------------|------------------------------|
| http://localhost:8080/                      | the back office (dev users: `aliya` / `dispatcher-dev`, `nurlan` / `manager-dev`) |
| http://localhost:8080/api/v2/move-orders    | API v2 (see [Midterm 2](#api-v2-and-what-happens-to-v1)) |
| http://localhost:8080/swagger-ui.html       | the API, clickable           |
| http://localhost:8080/v3/api-docs           | the OpenAPI spec             |
| http://localhost:8080/actuator/health       | `{"status":"UP"}`            |
| http://localhost:8080/api/v1/move-orders    | `POST` here with a token (see REST API) |
| http://localhost:8080/api/v1/auth/login     | `POST` here to get the token |

Boundary checks (each prints nothing):

```bash
grep -rE "java\.sql|org\.springframework|jakarta\.|ResponseEntity" move-order-domain/src/main/java
grep -rn "dev-only-move-orders" move-order-app/src/main/java          # the dev JWT secret
grep -rnE "\{noop\}|formLogin\(Customizer|anyRequest\(\)\.permitAll" move-order-app/src/main
grep -rE "jdbc:postgresql|http://" move-order-app/src/main/java
grep -rnE "new RestClient|WebClient|randomUUID" move-order-app/src/main/java/io/github/warfolame/moveorder/handler/ApiErrorAdvice.java move-order-app/src/main/java/io/github/warfolame/moveorder/handler/SecurityErrors.java move-order-app/src/main/java/io/github/warfolame/moveorder/client
grep -rn "jakarta.persistence" move-order-app/src/main/java --include=*.java -l | grep -v /persistence/
```
