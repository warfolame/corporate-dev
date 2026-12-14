# Jira: board `MOVE`

One story per step of a lab. The same key is in the commit message and in the title of the lab's pull
request, so a story, a commit and a pull request point at each other. Copy each row into Jira as a
Story (project key `MOVE`) and drag it to **Done** when its pull request is merged.

| Key | Lab | Summary | Done when |
|---|---|---|---|
| MOVE-1 | Lab 1 | Extract `MoveOrderRule` with two implementations | the status table and the deposit stop-factor are two rules behind one interface; tests per rule |
| MOVE-2 | Lab 2 | Join Spring Boot to move orders | the rules are beans; the app starts; the domain has no Spring import |
| MOVE-3 | Lab 3 | Split surrogate `MoveOrderId` from business `MoveOrderNumber` | UUID id and `MO-2026-0042` number are two value types |
| MOVE-4 | Lab 3 | Mock the deposit payments port | `DepositPayments` port in the domain, a mock in tests |
| MOVE-5 | Lab 3 | Store move orders in PostgreSQL over JDBC | one table, `UNIQUE` business key, a duplicate stays one row, rollback test |
| MOVE-6 | Lab 4 | REST contract for move orders | POST 201 + Location, GET 200, 400, 404, 409, one error body |
| MOVE-7 | Lab 4 | Config in yaml, dev and prod profiles, actuator health | `DownstreamProperties`, no URL or password in Java, health and info only |
| MOVE-8 | Lab 5 | Spring Security with JWT | login returns a 15-minute token; 401 without it |
| MOVE-9 | Lab 5 | Two roles, the locked action | complete is `MANAGER` only: 403 for a dispatcher |
| MOVE-10 | Lab 5 | The auth page | sign in, countdown, log out; the token only in memory |
| MOVE-11 | Lab 6 | Settle with the payment provider before `COMPLETED` | `RestClient` with the yaml timeout; timeout or 5xx is 503, other 4xx 422; the row stays; one POST |
| MOVE-12 | Lab 6 | One correlation id | `CorrelationFilter` first; the same id in the header, the error body, the outbound call and the log |
| MOVE-13 | Lab 6 | Dockerfile, Actions verify, CHANGELOG, freeze | JRE + one jar, user `app`; `mvn verify` on every push and pull request; local health 200 |
| MOVE-14 | Midterm 2 | The back office of a moving company | cancel, prices, crews and bookings, history, API v2, staff, report, SMS after commit, Flyway, the web page, the image job |
| MOVE-15 | Final | Two Maven modules and JPA | `move-order-domain` without Spring; `MoveOrderEntity` + `MoveOrderRepository`; register and count through JPA; `ddl-auto: validate` |
| MOVE-16 | Final | CD to Render | `deploy` job only on `main` after green `verify` and `image`; hook in the secret `RENDER_DEPLOY_HOOK`; Render web service + PostgreSQL, `prod`, auto-deploy off; public health 200 |
| MOVE-17 | Final | A page for customers, and the criteria fixes | no `HTTP 200` or codes on the page; logout shows the 401 as "signed out"; four-row status table; tests clean with `DELETE` |

## Pull requests

| Pull request | Stories |
|---|---|
| `lab-02` → `main` (merged) | MOVE-2 |
| `lab-01` → `main` (merged) | MOVE-1 |
| `lab-03` → `main` | MOVE-3 MOVE-4 MOVE-5 |
| `lab-04` → `lab-03` | MOVE-6 MOVE-7 |
| `claude/fifth-lab-work-cnprjx` → `lab-04` | MOVE-8 MOVE-9 MOVE-10 |
| `claude/focused-cray-o9plix` → `claude/fifth-lab-work-cnprjx` | MOVE-11 … MOVE-17 |

Each pull request is based on the one before it, so each shows only its own lab. They are merged from
the top of the chain down: Lab 6 and the final into Lab 5, Lab 5 into Lab 4, Lab 4 into Lab 3, Lab 3 into
`main`. The push to `main` then runs `verify`, `image` and `deploy`.
