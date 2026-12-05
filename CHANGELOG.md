# Changelog

Move Order Tracker (CSS-3008). Each line is something already in this repository.

## Rating 2
- Domain: move order `REQUESTED -> SCHEDULED -> IN_PROGRESS -> COMPLETED`, two rules (status table, deposit stop-factor)
- Storage: PostgreSQL over JDBC, one table, `UNIQUE` business key, duplicate stays one row
- REST: POST, GET, 201, 400, 404, 409
- Security: login, two roles (`DISPATCHER`, `MANAGER`), 401, 403; complete is `MANAGER` only
- Config: dev and prod, health and info
- Integration: settle with the payment provider before `COMPLETED`; timeout or 429/5xx is 503 `DOWNSTREAM`, other 4xx is 422 `DOWNSTREAM_REJECTED`, the row stays `IN_PROGRESS`, one POST; correlation id, one log line
- Delivery: Dockerfile, Actions verify, local health 200
- Frozen: bug fixes only until the defense
