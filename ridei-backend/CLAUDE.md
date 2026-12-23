# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

Ridei is a platform for motorcycle racing events. This repo is a Maven multi-module monorepo of Spring Boot 3.3.5 / Java 21 microservices. Detailed docs live in `docs/` (architecture, API reference, database, deployment, error handling) — consult them before larger changes.

## Commands

Use the Maven wrapper from the repo root (`./mvnw` in Git Bash, `.\mvnw.cmd` in PowerShell).

```bash
docker compose up -d                       # Postgres 16 (ridei-postgres :5432, db ridei_identity) + PostGIS (ridei-postgis :5433, db ridei_circuits)
./mvnw spring-boot:run -pl ridei-identity -Dspring-boot.run.profiles=local   # port 8081
./mvnw spring-boot:run -pl ridei-garage   -Dspring-boot.run.profiles=local   # port 8082
./mvnw spring-boot:run -pl ridei-circuits -Dspring-boot.run.profiles=local   # port 8083
./mvnw spring-boot:run -pl ridei-sessions -Dspring-boot.run.profiles=local   # port 8084
./mvnw clean package -pl ridei-garage -am -DskipTests   # build one module
./mvnw clean verify                        # build + all tests
./mvnw test -pl ridei-garage -Dtest=MotorbikeTest        # single test class
./mvnw test -pl ridei-garage -Dtest=MotorbikeTest#methodName      # single test method
```

- Running requires the `local` profile: `application-local.yml` (git-ignored) holds real DB credentials, R2 credentials and the ES256 JWT key pair. `application.yml` has only `${ENV_VAR}` placeholders. See `docs/getting-started.md` for generating keys and creating the separate `ridei_garage` / `ridei_sessions` databases and roles (not created by docker-compose).
- There is no linter configured.
- Tests are plain JUnit 5 + AssertJ + Mockito unit tests (no Spring context, no DB) for domain models and application services; see `docs/testing.md`. Exceptions: `ridei-circuits` also has `@WebMvcTest` slices (`*Test`) and Testcontainers/PostGIS integration tests (`*IT`, run by failsafe in `verify` — **`./mvnw verify` needs Docker**); `ridei-sessions` has `@WebMvcTest` slices (`SessionApiTest`, `SessionEnduroApiTest`) and Testcontainers/Postgres ITs (`MigrationsIT`, `ProcessingQueueIT`). Coverage is still small — most controllers, persistence and R2 adapters are untested. After moving/renaming packages run `./mvnw clean verify`, since stale classes in `target/` can hide broken imports.

## Feature workflow (specs first)

Functional specs and API contracts live in the sibling repo `ridei-specs` (`C:/Users/Roger/Documents/SoftwareProjects/GITHUB/ridei-specs`), one folder per feature; see its `docs/FLUX.md`. New work goes spec → approved contract → `/pla <slug>` → `/aprova-pla <slug>` (human only) → `/implementa <slug>` → `/verifica <slug>`. Tests cite the acceptance-criterion ID (`PREFIX-NN`) in their `@DisplayName`. If the code needs something the spec or contract does not say, stop and ask instead of deciding.

## Architecture

### Modules
- `ridei-identity` (`com.ridei.identity`) — registration, login (password + Google), JWT issuing, refresh tokens, email verification, password reset, multi-step onboarding, profile pictures. Also hosts a small `com.ridei.landing` package (waitlist), picked up via `@ComponentScan` in `IdentityServiceApplication`.
- `ridei-garage` (`com.ridei.garage`) — users' motorbikes, brands catalog, motorbike photos.
- `ridei-circuits` (`com.ridei.circuits`) — catalog of venues → tracks → layouts with deduplication (trigram + distance) and admin merges; PostGIS database. Its `domain` package is pure Java (no Lombok, unlike the other modules). See `docs/circuits.md`.
- `ridei-sessions` (`com.ridei.sessions`) — recorded sessions: GPS lap/sector timing, ideal lap, speed–distance traces, corner analysis, personal records, plus manual lap times from before Ridei (`ManualLapTime`, no GPS: history and evolution only, never ideal lap/sectors). Since sesiones-enduro also enduro **trail networks** (`TRAIL_NETWORK` tracks timed with a gate), sessions without venue, association by trace, metrics, engine hours, rider notices and a per-track processing queue. Plain Postgres (`ridei_sessions` in `ridei-postgres`). Calls circuits and garage over HTTP **forwarding the rider's bearer token** on rider requests (upload/recalculate/association, manual times, import preview); background work (queue worker, circuits change-log poller, startup backfills) uses a **`SERVICE` token** from identity (`serviceCatalog` bean, `@Qualifier`). Catalog changes reprocess sessions, so the layout snapshot is no longer frozen for good. Pure-Java domain like circuits. See `docs/sessions.md` §7.

The services are deliberately independent bounded contexts: **no shared/common module**, no Maven dependency between them, separate databases with **no cross-DB foreign keys**. Duplicated infrastructure (e.g. `JwtAuthenticationFilter`, `SecurityConfig`, `ApiError`, `ImageContentType`, `PresignedUpload`) is intentional — don't extract it into a shared library. New services should follow the `ridei-garage` pattern.

### Hexagonal / DDD layout (both modules)
- `domain/model` — aggregates, value objects (`*Id`, `Email`, `Username`, …), enums. Aggregates use static factories (`register()` / `reconstitute()`-style) to enforce invariants.
- `domain/port/out` — `*Port` interfaces for repositories, storage, email, etc. (owned by the domain).
- `application/port/in` — one `*UseCase` interface per use case. They live in `application`, not `domain`, because their signatures use `*Command` records; the domain must never import from `application` or `infrastructure`.
- `domain/exception` — domain exceptions (plain `RuntimeException`s).
- `application` — `*Service` implementing a use case, plus `*Command` records as input. Services are plain classes (no `@Service`); the only Spring annotation used is `@Transactional`, which every write use case must carry.
- `infrastructure/adapter/in/rest` — controllers, request/response DTOs, `GlobalExceptionHandler`; `infrastructure/adapter/out/*` — `@Component` adapters implementing outbound ports (JPA, Cloudflare R2, SMTP, Google, BCrypt, JWT).
- `infrastructure/config/BeanConfig` — **every application service is wired manually here**. Adding a use case means: UseCase interface in `application/port/in`, Service + Command in `application`, a `@Bean` in `BeanConfig`, then the controller endpoint.

### Cross-cutting conventions
- **Auth**: `ridei-identity` signs JWTs with ES256 (private key); other services only verify with the public key (`jwt.public-key`). Never introduce a shared symmetric secret. Service-to-service calls in the background use a `SERVICE`-role token that identity issues (`POST /api/v1/auth/service-token`) against an assertion signed with the calling service's own ES256 key (only sessions so far); circuits accepts it only on `/internal/**` and its `GET`s. Revocation (`tv` claim, bumped on password change): identity checks it against the DB; `ridei-circuits` checks it online via identity's `GET /api/v1/auth/validate` (cached 60 s, `503` if identity is down); garage does not check it yet.
- **Ownership / anti-IDOR**: the current user is always taken from the JWT subject (`UserId.of(authentication.getName())`, `OwnerId.of(...)`), never from request bodies or paths. In garage, load owned aggregates via `OwnedMotorbikes.require(...)`, which returns `MotorbikeNotFoundException` (404) for both missing and not-owned.
- **Errors**: domain exceptions are mapped to HTTP statuses in each module's `GlobalExceptionHandler`, returning `ApiError` (with a machine-readable `code` where the contract defines one). New domain exceptions need a handler entry there. Garage's `ApiError` has no `timestamp` field (unlike identity's) — a known, intentional-for-now divergence.
- **Images**: uploads use a presign → client uploads directly to Cloudflare R2 → confirm flow (`Request…UploadService` / `Confirm…Service`).
- **Scheduling**: `@Scheduled` delays in properties must be ISO-8601 (`PT10S`) or milliseconds; Spring 6.1 rejects `10s` at startup.
- **DB**: Flyway migrations in `<module>/src/main/resources/db/migration/` (`V<n>__description.sql`), Hibernate `ddl-auto: validate` — every entity change needs a new migration; never edit an applied one.
- **i18n (identity)**: user-facing emails/pages use `messages*.properties` (default, `es`, `ca`) and Thymeleaf templates in `templates/`; locale flows through commands (e.g. `RegisterUserCommand.locale`). Keep all three properties files in sync.

### Deployment
Database backups: `ops/backup/` (encrypted `pg_dump` to R2 via a systemd timer, see `docs/deployment.md` §10). Identity and garage run on an Ubuntu server as systemd units (`ridei-identity`, `ridei-garage`; `ridei-circuits` and `ridei-sessions` not deployed yet — see `docs/deployment.md` §3.6–3.7) with profile `prod`, secrets injected from `/etc/<service>/*.env`. See `docs/deployment.md` before adding new env vars.
