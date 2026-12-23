# Getting Started

## Prerequisites

| Tool | Minimum version | Purpose |
|---|---|---|
| JDK | 21 | Compile and run the application |
| Maven | 3.9+ | Build tool (or use the included `mvnw` wrapper) |
| Docker | 24+ | Run PostgreSQL via Docker Compose |
| Docker Compose | 2.x | Orchestrate the local database |

---

## 1. Clone the repository

```bash
git clone https://github.com/ridei/ridei-backend.git
cd ridei-backend
```

---

## 2. Start the database

The project ships with a `docker-compose.yml` at the root that starts a PostgreSQL 16 instance pre-configured for local development. Both `ridei-identity` and `ridei-garage` run against this same container, each with its own database and role.

```bash
docker compose up -d
```

This creates `ridei-identity`'s database:

| Parameter | Value |
|---|---|
| Host | `localhost` |
| Port | `5432` |
| Database | `ridei_identity` |
| User | `ridei` |
| Password | `ridei_dev` |

`ridei-garage`'s database isn't created automatically — provision it once against the running container:

```bash
docker exec -it ridei-postgres psql -U ridei -d postgres \
  -c "CREATE USER ridei_garage WITH PASSWORD 'ridei_garage_dev';" \
  -c "CREATE DATABASE ridei_garage OWNER ridei_garage;" \
  -c "REVOKE CONNECT ON DATABASE ridei_garage FROM PUBLIC;"
```

`ridei-sessions` also lives in this container, in its own database:

```bash
docker exec -it ridei-postgres psql -U ridei -d postgres \
  -c "CREATE USER ridei_sessions WITH PASSWORD 'ridei_sessions_dev';" \
  -c "CREATE DATABASE ridei_sessions OWNER ridei_sessions;" \
  -c "REVOKE CONNECT ON DATABASE ridei_sessions FROM PUBLIC;"
```

Data is persisted in a named Docker volume (`ridei_postgres_data`) and survives container restarts.

`ridei-circuits` needs PostGIS, so it runs in its own container (`ridei-postgis`, image `postgis/postgis:16-3.4`), started by the same `docker compose up -d`. Its database and role are created automatically:

| Parameter | Value |
|---|---|
| Host / port | `localhost:5433` |
| Database | `ridei_circuits` |
| User / password | `ridei_circuits` / `ridei_circuits_dev` |

Locally that role is the container's superuser, so Flyway's `V1` creates the `postgis` and `pg_trgm` extensions itself (in production a superuser has to create `postgis` beforehand — see [deployment.md](deployment.md)).

Verify the database is healthy:

```bash
docker compose ps
```

You should see `ridei-postgres` with status `healthy`.

---

## 3. Run database migrations

Flyway migrations run automatically on each service's startup. No manual step is needed — `ridei-identity` applies scripts from `ridei-identity/src/main/resources/db/migration/`, `ridei-garage` from its own `ridei-garage/src/main/resources/db/migration/`, each against its own database only.

---

## 4. Generate a local JWT key pair (one-time)

`ridei-identity` signs tokens with ES256 (asymmetric); `ridei-garage` verifies them with the matching public key. Neither has a usable default — you need a real key pair even for local dev (a local one, never reused in production).

Using `jshell` (no external tools required):

```bash
jshell
```
```java
var kpg = java.security.KeyPairGenerator.getInstance("EC");
kpg.initialize(new java.security.spec.ECGenParameterSpec("secp256r1"));
var kp = kpg.generateKeyPair();
var priv = java.util.Base64.getEncoder().encodeToString(kp.getPrivate().getEncoded());
var pub = java.util.Base64.getEncoder().encodeToString(kp.getPublic().getEncoded());
System.out.println("JWT_PRIVATE_KEY=" + priv);
System.out.println("JWT_PUBLIC_KEY=" + pub);
```

Or with OpenSSL (Git Bash on Windows, since `openssl` isn't on the plain PowerShell `PATH`):

```bash
openssl ecparam -name prime256v1 -genkey -noout -out local_private.pem
openssl pkcs8 -topk8 -nocrypt -in local_private.pem -outform DER | base64 -w0
openssl ec -in local_private.pem -pubout -outform DER | base64 -w0
```

Paste the two Base64 values (no `-----BEGIN...-----` headers) into:

- `ridei-identity/src/main/resources/application-local.yml`:
  ```yaml
  jwt:
    private-key: <JWT_PRIVATE_KEY value>
    public-key: <JWT_PUBLIC_KEY value>
  ```
- `ridei-garage/src/main/resources/application-local.yml` — **only** the public key, same value as above:
  ```yaml
  jwt:
    public-key: <same JWT_PUBLIC_KEY value>
  ```

---

## 5. Start the services

```bash
# ridei-identity (port 8081)
./mvnw spring-boot:run -pl ridei-identity -Dspring-boot.run.profiles=local

# ridei-garage (port 8082) — in a separate terminal
./mvnw spring-boot:run -pl ridei-garage -Dspring-boot.run.profiles=local

# ridei-circuits (port 8083) — in a separate terminal
./mvnw spring-boot:run -pl ridei-circuits -Dspring-boot.run.profiles=local

# ridei-sessions (port 8084) — needs circuits and garage running to upload sessions
./mvnw spring-boot:run -pl ridei-sessions -Dspring-boot.run.profiles=local
```

`ridei-sessions/src/main/resources/application-local.yml` (git-ignored) needs the datasource above (`jdbc:postgresql://localhost:5432/ridei_sessions`, `ridei_sessions` / `ridei_sessions_dev`) and the same `jwt.public-key`. `CIRCUITS_BASE_URL` / `GARAGE_BASE_URL` default to `localhost:8083` / `:8082`.

Background work in sessions (circuits change-log poller, processing queue) uses a `SERVICE` token from identity, so sessions needs its **own** EC P-256 key pair (without it the log shows `sessions.service-auth.private-key is not configured` every 10 s, and queued jobs are parked):

```bash
openssl ecparam -name prime256v1 -genkey -noout -out svc.pem
openssl pkcs8 -topk8 -nocrypt -in svc.pem -outform DER | base64 -w0   # → sessions: service-auth: private-key
openssl ec -in svc.pem -pubout -outform DER | base64 -w0              # → identity: service-clients: ridei-sessions: public-key
rm svc.pem
```

Put the private key in sessions' `application-local.yml` (`sessions.service-auth.private-key`) and the public key in identity's (`identity.service-clients.ridei-sessions.public-key`), then restart **both**.

`ridei-circuits/src/main/resources/application-local.yml` (git-ignored) only needs the `ridei-postgis` datasource above and the same `jwt.public-key` as garage:

```yaml
spring:
  datasource:
    url: jdbc:postgresql://localhost:5433/ridei_circuits
    username: ridei_circuits
    password: ridei_circuits_dev
jwt:
  public-key: <same base64 public key as ridei-identity / ridei-garage>
```

Admin endpoints (`/api/v1/circuits/admin/**`) need a token with role `ADMIN`. No API grants that role; promote a user by hand in `ridei_identity` and log in again so the new role reaches the token:

```bash
docker exec -it ridei-postgres psql -U ridei -d ridei_identity \
  -c "UPDATE users SET role = 'ADMIN' WHERE email = 'you@example.com';"
```

You should see, respectively:
```
Started IdentityServiceApplication in X.XXX seconds
```
```
Started GarageServiceApplication in X.XXX seconds
```

If using the IDE's Run/Debug panel instead of the CLI, make sure the launch config for each service sets `SPRING_PROFILES_ACTIVE=local` (see `.vscode/launch.json`) — running via the ▶ button directly on `main()` skips this and the app falls back to the default profile, which has no real database credentials or JWT keys.

---

## 6. Verify the services are up

```bash
curl -s -o /dev/null -w "%{http_code}" http://localhost:8081/api/v1/users/register \
  -X POST -H "Content-Type: application/json" \
  -d '{}'
# Expected: 400 (validation errors — the server is running and validating the empty body)

curl -s -o /dev/null -w "%{http_code}" http://localhost:8082/api/v1/garage/motorbikes
# Expected: 401 (no token — the server is running and enforcing auth)
```

---

## 7. (Optional) Build without running

```bash
# Build all modules, skip tests
./mvnw clean package -DskipTests

# Build and run all tests
./mvnw clean verify

# Build a single module and whatever it depends on
./mvnw clean package -pl ridei-garage -am -DskipTests
```

---

## Environment profiles

| Profile | File | Purpose |
|---|---|---|
| Default | `application.yml` | Shared base configuration (placeholders only, resolved from real env vars in production) |
| Local | `application-local.yml` | Local overrides, git-ignored, real values written directly (including the JWT key pair from step 4) |

---

## Stop everything

```bash
docker compose down
```

To also remove the persisted volume (full reset):

```bash
docker compose down -v
```
