# cartati-team-a — Équipe A — Commerçant et banque acquéreur

Part of **CARTATI**. Jira component: `Equipe-A` (project key `CFL`).
Shared contracts, starter services and deployment live in
[`cartati-platform`](https://github.com/cartati-ensam/cartati-platform).

## Services

| Service | Port | Database | Responsibility |
|---|---|---|---|
| `acquirer-service` | 8082 | `acquirer_db` | Owns transactionId, the payment status machine (EN_ATTENTE stays pending, never accepted by default), OTP resubmission, cancellation before capture. Calls the switch. Owner: P1. |
| `merchant-service` | 8083 | `merchant_db` | Merchants, terminals, transaction list (from `transaction.status.changed`), refunds (sole owner: calls switch `/refunds`), voids (via acquirer cancel), daily statements. Not on the authorization path. Owner: P2. |

## Frontend

| Folder | What |
|---|---|
| `frontend/merchant-web` | Angular 17+ app: demo shop + payment page, simulated terminal (card entry, QR scan), merchant space. One app, lazy-loaded routes per area. |

## Run locally

Prerequisites: Java 21, Maven 3.9, Docker.

```bash
# 1. Shared infra (postgres with one DB per service, rabbitmq, zipkin, prometheus, grafana)
#    from the cartati-platform repo:
docker compose -f ../cartati-platform/deploy/docker-compose.infra.yml --env-file ../cartati-platform/deploy/.env up -d

# 2. Discovery + gateway + user-service (cartati-platform), or run them from the IDE

# 3. Stubs of the other teams (if they are not running)
docker compose -f stubs/docker-compose.stubs.yml up -d

# 4. A service
mvn -pl services/<service> spring-boot:run
```

Swagger UI: `http://localhost:<port>/swagger-ui.html` · Health: `/actuator/health`

## Contracts

Clients/servers are generated from `cartati-platform/contracts` at the tag set in
`pom.xml` → `contracts.version`. Moving to a new version is a PR linked to a Jira ticket.

## Conventions

See `cartati-platform/docs/conventions.md` — branches `feature/CFL-42-short-name`,
commits `CFL-42 add automatic reversal`, PR title starts with the Jira key.
