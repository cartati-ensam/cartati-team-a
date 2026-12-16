# cartati-team-a — Équipe A — Commerçant et banque acquéreur

Part of **CARTATI**. Jira component: `Equipe-A` (project key `CFL`).
Shared contracts, starter services and deployment live in
[`cartati-platform`](https://github.com/cartati-ensam/cartati-platform).

```
cartati-team-a/
├── backend/                  Maven build (parent pom + wrapper): the Spring Boot service
│   └── acquirer-service/     modules: payment, merchant
├── frontend/
│   └── merchant-web/         Angular: shop, terminal, merchant space (hosted on Vercel)
├── stubs/                    WireMock stub of the switch
└── .github/workflows/        backend.yml, frontend-merchant-web.yml
```

## Service

| Service | Port | Database | Modules (owner) |
|---|---|---|---|
| `acquirer-service` | 8082 | `acquirer_db` | **payment** (P1 Hanane): owns transactionId, the payment status machine (EN_ATTENTE stays pending, never accepted by default), OTP resubmission, simulated terminal, cancellation before capture. Calls the switch and publishes `transaction.status.changed`.<br>**merchant** (P2 Mohamed): merchants, terminals, transaction list, refunds (sole owner: calls switch `/refunds`, refunded never above captured), voids (through the payment module's cancel), daily statements. Not on the authorization path. |

### Modules inside the service (ADR-0004)

acquirer-service is one Spring Boot app split into modules, one top-level package each, with the
usual layers inside:

```
com.cartati.acquirer
├── AcquirerServiceApplication
├── shared/                   what every module needs (logging)
├── payment/                  domain/ dto/ repository/ service/ web/ client/ config/ exception/ messaging/ util/
└── merchant/                 domain/ dto/ mapper/ repository/ service/ web/ exception/
```

- A module calls another one **only through its `service` package**, never its repositories,
  entities or controllers. `ModuleBoundariesTest` (ArchUnit) fails the build otherwise.
- Inside the app, modules call each other in Java: the merchant module reads the payments through
  the payment module's services (one local transaction for a refund), no copy fed by events.
  RabbitMQ is only for talking to **other** services.
- Each module has its own error handler (`PaymentExceptionHandler`, `MerchantExceptionHandler`),
  scoped to its own controllers, so each keeps its error format.
- One database, each module owns its tables. One Flyway folder per module:
  `db/migration/payment` (V1 to V99) and `db/migration/merchant` (V100 and up).

## Frontend

| Folder | What |
|---|---|
| `frontend/merchant-web` | Angular 17+ app: demo shop + payment page, simulated terminal (card entry, QR scan), merchant space. One app, lazy-loaded routes per area. Calls the gateway only. Hosted on Vercel, not in Docker. |

## Run locally

Prerequisites: Java 21, Docker. Maven is not needed: use the wrapper in `backend/`.

acquirer-service uses `cartati-common`, published to GitHub Packages. CI downloads it with its
token. Locally, either add a GitHub token with `read:packages` to `~/.m2/settings.xml` (server
id `github`), or install it from the platform sources:
`../cartati-platform/mvnw -f ../cartati-platform/libs/cartati-common/pom.xml install -DskipTests`.

```bash
# 1. Shared infra (postgres with one DB per service, rabbitmq, zipkin), from cartati-platform:
docker compose -f ../cartati-platform/deploy/docker-compose.infra.yml --env-file ../cartati-platform/deploy/.env up -d

# 2. Discovery + gateway + user-service (cartati-platform), or run them from the IDE

# 3. Stub of the switch (if the real one is not running)
docker compose -f stubs/docker-compose.stubs.yml up -d

# 4. The service
cd backend
./mvnw -pl acquirer-service spring-boot:run

# All builds and tests (what CI runs; tests start PostgreSQL and RabbitMQ with Testcontainers)
./mvnw verify
```

Swagger UI: `http://localhost:8082/swagger-ui.html` · Health: `/actuator/health`

## CI/CD

`.github/workflows/backend.yml`: build and tests on every PR; on `main`, CI builds the jar, then
the image `ghcr.io/cartati-ensam/acquirer-service:<sha>` (and `latest`). The Dockerfile only
copies the jar: no Maven and no secret inside Docker.

## Contracts

Clients/servers are generated from `cartati-platform/contracts` at the tag set in
`backend/pom.xml` → `contracts.version`. Moving to a new version is a PR linked to a Jira ticket.

## Conventions

See `cartati-platform/docs/conventions.md` — branches `feature/CFL-42-short-name`,
commits `CFL-42 add automatic reversal`, PR title starts with the Jira key.
