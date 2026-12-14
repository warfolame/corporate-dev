# Changelog

Move Order Tracker (CSS-3008). Each line is something already in this repository.

## Final (session)
The freeze was lifted a second time, only for what the session criteria ask for. No new endpoint, no new
table, no new migration.
- MOVE-15 Two Maven modules: `move-order-domain` (plain Java, no compile dependency) and `move-order-app` (Spring Boot); the Dockerfile builds `-pl move-order-app -am`
- MOVE-15 JPA for the order row: `MoveOrderEntity` (`@Entity`), `MoveOrderRepository`; register and count go through JPA; `ddl-auto: validate`, Flyway owns the schema
- MOVE-16 CD: a `deploy` job after `verify` and `image`, only on a push to `main`; it calls the Render deploy hook from the secret `RENDER_DEPLOY_HOOK`; a pull request stops at `verify`, the `image` job runs on pushes only
- MOVE-16 The server: one Render Docker web service + Render PostgreSQL, profile `prod`, auto-deploy off; env names `SPRING_PROFILES_ACTIVE`, `CSS_DB_URL`, `CSS_DB_USER`, `CSS_DB_PASSWORD`, `CSS_JWT_SECRET`, `APP_DOWNSTREAM_BASEURL`
- MOVE-17 The page reads like a product: sentences instead of `HTTP 200`, codes and API paths; a failure shows a reference for support (the correlation id); a technical log folded away at the bottom; dev users only on `localhost`
- MOVE-17 Logout: the token is dropped, the next call (`GET /api/me`, no token) gets 401, the page says "You are signed out"
- MOVE-17 The status table is exactly four rows, the same four in `MoveOrderPolicyTest`; the rest of the lifecycle has its own `@CsvSource`
- MOVE-17 Tests clean the tables with `DELETE` (children first), no `DROP` or `TRUNCATE`
- Tests: 268 (64 in `move-order-domain`, 204 in `move-order-app`), all green; the status rows moved into two tables, none was dropped

## Midterm 2
MOVE-14. The Rating 2 freeze was lifted once: after Lab 6 the teacher asked for a bigger product ("too dry and
small"). Everything below came in that one step; then the project was frozen again.
- Lifecycle: `CANCELLED` from `REQUESTED` or `SCHEDULED`, with a reason; a booked crew's day is freed
- Orders carry the customer, the phone (masked in lists), both addresses, rooms, distance, floor, elevator
- Price: `PriceCalculator` from the yaml tariff (`app.pricing`), lines a customer can check, deposit 20 % rounded up to 100; stored with the order
- Crews: size 2..8, up to 2 rooms per mover, active or not; one move per crew per day (`UNIQUE (crew_id, move_date)`, 409 `CREW_BUSY`); 409 `CREW_UNAVAILABLE`
- Deposit, book a crew for a day, start on that day (Asia/Almaty), complete (Lab 6), cancel
- History of every order: type, status, actor, note, correlation id
- API v2: orders with search, filter and pages, quotes, crews, report, staff; v1 unchanged but deprecated (`Deprecation`, `Sunset`, `Link` headers)
- Staff logins in `app_user` (BCrypt), added and disabled by a manager; prod's first manager from `CSS_BOOTSTRAP_MANAGER` / `CSS_BOOTSTRAP_PASSWORD`; no dev users in prod
- Report for managers: orders per status, revenue, open pipeline, deposits owed, the next 7 days of moves
- SMS to the customer as a side effect after the commit (`APP_NOTIFICATIONS_BASEURL`, else the provider's address; 1s); a failure is logged and counted, the change stays
- Flyway: `V1`..`V5`, Lab 5 databases baselined at V1; dev demo data in `db/dev/afterMigrate.sql`
- Micrometer counters `move_orders.events{type}`, `notifications{outcome}`
- The web page is the back office: orders, order card with actions and history, new order with a live price, crews, report, staff
- CI: a second job builds the image after a green verify and starts it in prod mode (health, migrations, bootstrap login, no dev users)
- Tests: 268 (was 197)
- Frozen again: bug fixes, README, diagram and CHANGELOG only until the week 15 defense

## Rating 2
- Domain: move order `REQUESTED -> SCHEDULED -> IN_PROGRESS -> COMPLETED`, two rules (status table, deposit stop-factor)
- Storage: PostgreSQL over JDBC, one table, `UNIQUE` business key, duplicate stays one row
- REST: POST, GET, 201, 400, 404, 409
- Security: login, two roles (`DISPATCHER`, `MANAGER`), 401, 403; complete is `MANAGER` only
- Config: dev and prod, health and info
- Integration: settle with the payment provider before `COMPLETED`; timeout or 429/5xx is 503 `DOWNSTREAM`, other 4xx is 422 `DOWNSTREAM_REJECTED`, the row stays `IN_PROGRESS`, one POST; correlation id, one log line
- Delivery: Dockerfile, Actions verify, local health 200
- Frozen: bug fixes only until the defense
