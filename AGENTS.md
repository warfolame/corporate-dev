# Notes for a coding agent (handoff)

Course project for CSS-3008 (Corporate Development): **Move Order Tracker**, the back office of a
moving company. The owner is a beginner: explain in simple Russian, step by step.

## Stack and layout

- Java 21, Spring Boot **4.1.1** (keep it; the teacher allowed it), Maven, two modules:
  - `move-order-domain`: plain Java, no compile dependency (no Spring). Status is an `enum` (keep it).
  - `move-order-app`: Spring Boot app (handler, config, persistence, client, static page, Flyway V1–V5).
- PostgreSQL 16. Flyway owns the schema; JPA (`MoveOrderEntity`, `MoveOrderRepository`) inserts and
  counts orders with `ddl-auto: validate`; everything else is JDBC (`JdbcTemplate`).
- JWT HS256 (15 min), roles `DISPATCHER` and `MANAGER`; dev users `aliya`/`dispatcher-dev`,
  `nurlan`/`manager-dev` (dev profile only). Prod's first manager: `CSS_BOOTSTRAP_MANAGER`/`_PASSWORD`.
- Web page: `move-order-app/src/main/resources/static/` (vanilla JS). The teacher wants it to read
  like a product: no HTTP codes, API paths or correlation ids in messages (technical log is folded).

## Build and run

```bash
docker compose up -d        # PostgreSQL 16 on localhost:5432, db/user/password css
mvn -B -ntp verify          # 268 tests: 64 domain + 204 app; tests DELETE rows, never DROP/TRUNCATE
mvn spring-boot:run         # from the root; dev profile; http://localhost:8080/
```

## CI/CD (`.github/workflows/ci.yml`)

`verify` on every push and pull request; `image` on pushes only; `deploy` only on a push to `main`
after both are green: it POSTs the Render deploy hook from the secret `RENDER_DEPLOY_HOOK`.
If Maven Central returns "could not find spring-boot-starter-parent 4.1.1" on a runner without cache,
it is a Central hiccup: re-run the failed job.

## Git state

- Work branch: `claude/focused-cray-o9plix`. Commit titles start with story ids (`MOVE-N ...`).
- Stacked pull requests, merged top-down by the owner: #6 (this branch → `claude/fifth-lab-work-cnprjx`)
  → #5 (→ `lab-04`) → #4 (→ `lab-03`) → #3 (→ `main`). `main` is still at Lab 2 until they are merged.
- Never commit secrets. Env names in git: `SPRING_PROFILES_ACTIVE`, `CSS_DB_URL`, `CSS_DB_USER`,
  `CSS_DB_PASSWORD`, `CSS_JWT_SECRET`, `APP_DOWNSTREAM_BASEURL` (+ optional `APP_NOTIFICATIONS_BASEURL`).

## Docs

`README.md` (English; section "Final: on the server" first), `CHANGELOG.md`, `DEFENSE.md` (Russian
defense notes and likely questions), `JIRA.md` (stories MOVE-1 … MOVE-17).

## Still to do

1. The owner sets up Render (free PostgreSQL 16 + Docker web service from `main`, auto-deploy off,
   health check `/actuator/health`, the env vars above, `APP_DOWNSTREAM_BASEURL=https://httpbin.org/anything`)
   and the GitHub secret `RENDER_DEPLOY_HOOK`, then merges #6, #5, #4, #3.
2. When the owner sends the public URL and the database creation date: replace every `FILL-IN` in
   `README.md` ("Final: on the server"), add PR numbers #5/#6 to `JIRA.md`, tick the README item in
   PR #6's checklist. The free Render database expires 30 days after creation.
3. Jira board `MOVE` with MOVE-1 … MOVE-17 from `JIRA.md` (the owner does it in the browser).
4. Later (postponed by the owner): a presentation with screenshots.
