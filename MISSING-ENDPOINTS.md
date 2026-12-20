# Missing endpoints: merchant-web

The merchant-web screens (shop, payment terminal, merchant space) need these endpoints. All MER endpoints and PAY-01 are implemented in acquirer-service, and USR-01 in user-service; only PAY-02 is still missing.

How the frontend handles them today:

- **Mock mode** (`environment.useMocks = true`, the default): each one is simulated in `src/app/data/**` with realistic data and every status.
- **HTTP mode**: every MER endpoint and PAY-01 are wired (CFL-107, CFL-111). The merchant space loads the merchant of the logged-in user (MER-01) before any page opens (`merchantLoadedGuard`). Only PAY-02 still throws `MissingEndpointError` (marker `// TODO(MISSING-ENDPOINT: PAY-02)`).

Owners follow the current architecture (ADR-0004: 8 services):

- `acquirer-service`: module `payment` (P1 Hanane) and module `merchant` (P2 Mohamed)
- `fraud-service`: module `token` (P4 Safia)
- `user-service`: P7 Mouad

All amounts are integer minor units (`amountMinor`, MAD cents). All errors are RFC 7807 `Problem` with a `code` from `contracts/common/common.yaml` (`ErrorCode`).

| id | endpoint | team | service | owner | screens | backend |
|---|---|---|---|---|---|---|
| PAY-01 | `POST /api/acquirer/payments/{transactionId}/cancel` | A | acquirer-service · payment | P1 Hanane | A-14 | implemented |
| PAY-02 | `POST /api/acquirer/payments` with `channel: WALLET_QR` + `qrPayload` | A (+ B) | acquirer-service · payment (+ fraud-service · token) | P1 Hanane (+ P4 Safia) | A-06 | missing |
| MER-01 | `GET /api/merchants/me` | A | acquirer-service · merchant | P2 Mohamed | A-10, A-11, A-12, A-15, A-16 | implemented |
| MER-02 | `GET /api/merchants/{merchantId}/transactions` | A | acquirer-service · merchant | P2 Mohamed | A-11 | implemented |
| MER-03 | `GET /api/merchants/{merchantId}/transactions/{transactionId}` | A | acquirer-service · merchant | P2 Mohamed | A-12 | implemented |
| MER-04 | `POST /api/merchants/transactions/{transactionId}/refund` | A | acquirer-service · merchant | P2 Mohamed | A-13 | implemented |
| MER-05 | `GET /api/merchants/{merchantId}/statements?date=YYYY-MM-DD` | A | acquirer-service · merchant | P2 Mohamed | A-15 | implemented |
| MER-06 | `GET /api/merchants/{merchantId}/dashboard` | A | acquirer-service · merchant | P2 Mohamed | A-10 | implemented |
| USR-01 | role `MERCHANT` in `POST /api/users` and the JWT | platform | user-service | P7 Mouad | S-01, A-10 to A-16 | implemented |

Endpoints already wired (they exist today):

- `POST /api/auth/login`, `POST /api/auth/change-password`, `GET /api/users/me` (user-service)
- `POST /api/acquirer/payments`, `GET /api/acquirer/payments/{transactionId}` and `POST /api/acquirer/payments/{transactionId}/cancel` (acquirer-service · payment, through P1 Hanane's `AcquirerPaymentService`)
- `GET /api/merchants/{merchantId}/terminals`
- `GET /api/merchants/me`, `GET /api/merchants/{merchantId}/statements?date=` and `GET /api/merchants/{merchantId}/dashboard` (acquirer-service · merchant, CFL-111). The statement's line types `PAYMENT`/`REFUND` are shown as « Paiement »/« Remboursement ».
- `GET /api/merchants/{merchantId}/transactions`, `GET /api/merchants/{merchantId}/transactions/{transactionId}` and `POST /api/merchants/transactions/{transactionId}/refund` (acquirer-service · merchant, CFL-107). After a refund the screen reads the transaction again (MER-03); a refund answered `REFUSEE` is shown as an error with its reason.

---

### PAY-01 — POST /api/acquirer/payments/{transactionId}/cancel

- **Screens:** A-14 (cancel modal on the transaction detail A-12)
- **Team / Service / Owner:** Team A / acquirer-service, module `payment` / P1 Hanane
- **Purpose:** Cancel an authorized payment **before capture**. The payment module only cancels before capture; refunds after capture belong to the merchant module (MER-04). The cardholder's hold is released.
- **Request:** no body. Path `transactionId` (UUID). The caller must be the merchant that owns the transaction.
- **Response:** `200 PaymentResponse` with `status: ANNULEE`:
  ```json
  { "transactionId": "…", "status": "ANNULEE", "amountMinor": 123456, "currency": "MAD", "maskedPan": "497010******1234", "respondedAt": "2026-12-17T14:40:00Z" }
  ```
  Errors:
  - `404 NOT_FOUND`: unknown transaction
  - `409 INVALID_STATUS_TRANSITION`: status is not `AUTORISEE` (already captured, refused, cancelled…)
  - `403 FORBIDDEN`: not this merchant's transaction
- **Notes:**
  - Idempotent: cancelling an already `ANNULEE` payment returns the same 200.
  - Needs a reversal towards the switch (`POST /api/switch/authorizations/{transactionId}/reversal`) so the issuer releases the hold.
  - Publishes `transaction.status.changed`.
  - **Status: implemented** in acquirer-service · payment (`PaymentController`), wired in the frontend (CFL-107). The `403` ownership check listed above is not done by the backend yet.

### PAY-02 — POST /api/acquirer/payments (channel WALLET_QR)

- **Screens:** A-06 (QR wallet payment on the terminal)
- **Team / Service / Owner:**
  - Team A / acquirer-service, module `payment` / P1 Hanane
  - with Team B / fraud-service, module `token` / P4 Safia, for detokenization
- **Purpose:** Pay with the QR shown by the cardholder app. The terminal reads a **token + one-time cryptogram**, never a PAN. Today `CreatePaymentRequest.pan` is required, so a QR payment cannot be sent.
- **Request:**
  ```json
  { "idempotencyKey": "uuid", "transactionId": "uuid", "merchantId": "uuid", "terminalId": "uuid",
    "amountMinor": 123456, "currency": "MAD", "channel": "WALLET_QR", "qrPayload": "CTI1.tok_7Q2F.cry_93ab41" }
  ```
  `pan`, `expiry` and `cvv` are absent when `channel = WALLET_QR`.
- **Response:** same `201 PaymentResponse` as a card payment (`AUTORISEE`, `REFUSEE` + `refusalCode`, or `EN_ATTENTE` on timeout).
  - `400 VALIDATION_ERROR`: unreadable QR payload
  - `REFUSEE` + `SUSPICION_FRAUDE`: replayed or expired cryptogram
- **Notes:**
  - The QR format `CTI1.<token>.<cryptogram>` is a proposal. It must be agreed with the cardholder app (Team C, P6 Soufiane, MISSING CRD-06 / TOK-01).
  - Where the token is resolved to a card (acquirer, switch or fraud-service · token) is to be decided by Team B.
  - A wallet payment does not ask for an OTP: the cryptogram already authenticates the cardholder.
  - **Status A-06 (simulated terminal):** the terminal reads `CTI1.<token>.<cryptogram>` via the
    « Simuler le scan » button or manual paste, validates it and sends it through
    `PaymentApi.payWallet`. In mock mode the token payment is `AUTORISEE`. The HTTP client still
    throws `PAY-02`: the real call stays blocked until the contract is validated/tagged
    (no `contracts-v1.0` tag exists in this workspace).

### MER-01 — GET /api/merchants/me

- **Screens:** all of the merchant space (A-10 to A-16: name, initials, merchant id used by every other call)
- **Team / Service / Owner:** Team A / acquirer-service, module `merchant` / P2 Mohamed
- **Purpose:** Find the merchant owned by the logged-in user. `MerchantResponse.ownerUserId` exists, but no endpoint looks it up from the `X-User-Id` set by the gateway.
- **Request:** no body. Uses the `X-User-Id` header (set by the gateway from the JWT, never trusted from the client).
- **Response:** `200 MerchantResponse` (same schema as `GET /api/merchants/{merchantId}`).
  - `404 NOT_FOUND`: no merchant linked to this user
- **Notes:**
  - The design also shows `legalName`, `mcc`, `address`, `contact` and a short code such as `MER-000142`. They are optional display fields (mocked today) and can be added to `MerchantResponse` later.
  - **Status: implemented** in acquirer-service · merchant: `X-User-Id` is resolved to `merchants.ownerUserId`; `404 NOT_FOUND` when none is linked.

### MER-02 — GET /api/merchants/{merchantId}/transactions

- **Screens:** A-11 (list with filters, search, pagination, CSV export of the page), A-10 (status mix links)
- **Team / Service / Owner:** Team A / acquirer-service, module `merchant` / P2 Mohamed
- **Purpose:** Paginated, filtered list of the merchant's payments. The merchant module feeds it from `transaction.status.changed`.
- **Request:** query parameters, all optional except paging:
  - `status`: a `TransactionStatus`
  - `q`: reference or transactionId prefix
  - `from`, `to`: ISO-8601 instants
  - `minMinor`, `maxMinor`
  - `page` (0-based), `size` (default 12)
- **Response:** `200` Spring-style page:
  ```json
  { "content": [ { "transactionId": "uuid", "reference": "TX-7B6F9A0E", "createdAt": "…", "maskedPan": "497010******1234",
                   "terminalLabel": "TPE-03", "channel": "TERMINAL", "status": "EN_ATTENTE", "refusalCode": null,
                   "amountMinor": 123456, "currency": "MAD", "cardholderName": null } ],
    "totalElements": 284, "totalPages": 24, "number": 0, "size": 12 }
  ```
- **Notes:**
  - `reference` is the first 8 hex characters of the transactionId, upper case, prefixed `TX-`. The frontend can compute it if the backend prefers not to.
  - Only the masked PAN is ever returned.
  - `403 FORBIDDEN` if `merchantId` is not the caller's merchant.
  - **Status: implemented** in acquirer-service · merchant: the list is a local projection fed by `transaction.status.changed` (queue `acquirer-service.transaction.status.changed`, V101 migration), idempotent on `eventId` and ordered by `sequence`.

### MER-03 — GET /api/merchants/{merchantId}/transactions/{transactionId}

- **Screens:** A-12 (detail, status timeline, refunds), and A-13/A-14 for the amounts
- **Team / Service / Owner:** Team A / acquirer-service, module `merchant` / P2 Mohamed
- **Purpose:** One transaction with everything the detail page shows.
- **Request:** path parameters only.
- **Response:** `200` = one MER-02 row plus:
  ```json
  { "authorizationCode": "K7M2Q9", "capturedMinor": 215000, "refundedMinor": 50000,
    "timeline": [ { "status": "EN_ATTENTE", "at": "…", "detail": "Demande envoyée au réseau" },
                  { "status": "AUTORISEE", "at": "…", "detail": "Code K7M2Q9 · montant réservé" } ],
    "refunds": [ { "refundId": "uuid", "reference": "RF-2C1D4E8B", "createdAt": "…", "type": "PARTIEL", "status": "REMBOURSEE", "amountMinor": 50000 } ] }
  ```
  - `400 VALIDATION_ERROR`: `X-User-Id` is missing
  - `403 FORBIDDEN`
  - `404 NOT_FOUND`
- **Notes:**
  - The timeline is the list of status changes the module received (`transaction.status.changed`), plus one entry per successful refund.
  - `refunds` contains decided refunds only (`REMBOURSEE` or `REFUSEE`).
  - "Remboursable restant" = `capturedMinor - refundedMinor`, computed by the frontend.
  - **Status: implemented** in acquirer-service · merchant. Accepted status events are stored in the merchant-local `merchant_transaction_status_events` table (V103) in the same transaction as the MER-02 projection; the merchant module never reads the payment module's history.

### MER-04 — POST /api/merchants/transactions/{transactionId}/refund

- **Screens:** A-13 (refund modal: total or partial, confirmation, success)
- **Team / Service / Owner:** Team A / acquirer-service, module `merchant` / P2 Mohamed (**the only owner of refunds**; it calls switch `POST /api/switch/refunds`)
- **Purpose:** Total or partial refund of a captured payment.
- **Request:**
  ```json
  { "refundId": "uuid", "transactionId": "uuid", "amountMinor": 50000, "currency": "MAD" }
  ```
  `refundId` is created once per opening of the modal, so a double click cannot refund twice (idempotent on `refundId`).
- **Response:** `200 MerchantRefundResponse`:
  ```json
  { "refundId": "uuid", "transactionId": "uuid", "status": "REMBOURSEE", "refusalCode": null,
    "amountMinor": 50000, "currency": "MAD", "capturedMinor": 215000, "refundedMinor": 50000,
    "respondedAt": "2026-12-17T14:40:00Z" }
  ```
  Errors:
  - `400 VALIDATION_ERROR`: `amountMinor ≤ 0` or refunded total > captured (the mock uses this; the switch contract answers 409 for the same case, so align them)
  - `401 UNAUTHENTICATED`: `X-User-Id` is missing
  - `409 INVALID_STATUS_TRANSITION`: payment not `CAPTUREE`
  - `409 IDEMPOTENCY_CONFLICT`: same `refundId` with different data
  - `504 UPSTREAM_TIMEOUT`
- **Notes:**
  - The module checks refunded ≤ captured **before** calling the switch, in one local transaction (no double refund).
  - Call MER-03 afterwards to read the updated `refundedMinor`, refund line and timeline.
  - **Status: implemented** in acquirer-service · merchant (P2 Mohamed); it was already present on `main` and was not changed by the MER-03/05/06 work.

### MER-05 — GET /api/merchants/{merchantId}/statements?date=YYYY-MM-DD

- **Screens:** A-15 (day picker, totals, lines, CSV and PDF export done in the browser)
- **Team / Service / Owner:** Team A / acquirer-service, module `merchant` / P2 Mohamed
- **Purpose:** Daily statement: collected, refunded, net (paid at the 23:30 clearing), and every operation of the day.
- **Request:** query `date` (local day, `YYYY-MM-DD`).
- **Response:**
  ```json
  { "date": "2026-12-17", "capturedMinor": 1975150, "capturedCount": 41, "refundedMinor": 129900, "refundedCount": 2, "netMinor": 1845250,
    "lines": [ { "at": "…", "time": "…", "reference": "TX-0C5D2E3A", "type": "PAYMENT", "maskedPan": "497010******1234",
                 "status": "CAPTUREE", "signedMinor": 4200, "amountMinor": 4200 } ] }
  ```
  - `400 VALIDATION_ERROR`: `date` is missing or not `YYYY-MM-DD`
  - `401 UNAUTHENTICATED`: `X-User-Id` is missing
  - `403 FORBIDDEN`: merchant is not the caller's
- **Notes:**
  - `signedMinor` is positive for money collected (`CAPTUREE`/`REMBOURSEE`), negative for a refund, and 0 when no money moved (refused, cancelled, pending).
  - `at` is the contract field; `time` is the same instant under the name the existing merchant-web model reads.
  - `type` is `PAYMENT` or `REFUND`; the browser maps it to the French display label.
  - **Status: implemented** in acquirer-service · merchant. The local day is `Africa/Casablanca`; totals and lines come from the merchant projections/refunds. Should still be reconciled with the clearing file of the same day (Team B, P4 Safia).

### MER-06 — GET /api/merchants/{merchantId}/dashboard

- **Screens:** A-10 (KPIs, 7-day revenue chart, today's status mix, 10 latest transactions)
- **Team / Service / Owner:** Team A / acquirer-service, module `merchant` / P2 Mohamed
- **Purpose:** One call for the whole dashboard. Without it, the frontend would need MER-02 several times with big pages.
- **Request:** path `merchantId`.
- **Response:**
  ```json
  { "revenueTodayMinor": 1845250, "revenueTrendPct": 12, "transactionsToday": 64, "pendingToday": 2,
    "acceptanceRatePct": 92.2, "refundsTodayMinor": 129900, "refundsTodayCount": 2, "activeTerminals": 3,
    "last7Days": [ { "day": "Ven", "date": "2026-12-11", "amountMinor": 1240000 } ],
    "statusMix": [ { "status": "CAPTUREE", "count": 41 } ],
    "latest": [ "… 10 MER-02 rows …" ] }
  ```
  - `401 UNAUTHENTICATED`: `X-User-Id` is missing
  - `403 FORBIDDEN`: merchant is not the caller's
- **Notes:**
  - "Pending" = `EN_ATTENTE` + `OTP_REQUIRED`.
  - The acceptance rate counts decided payments only (accepted / (accepted + refused)). It is returned as a number with one decimal because merchant-web formats it with `toFixed`.
  - `day` is retained for the existing chart even though the frontend can compute it from `date`.
  - Today, `revenueTodayMinor` and the 7-day series use `CAPTUREE` events recorded in the merchant-local status history (V103); all day boundaries use `Africa/Casablanca`.
  - **Status: implemented** in acquirer-service · merchant.

### USR-01 — Role MERCHANT (user-service)

- **Screens:** S-01 (login redirects a merchant to `/marchand`), every merchant screen (route guard `roleGuard('MERCHANT')`)
- **Team / Service / Owner:** platform / user-service / P7 Mouad
- **Purpose:** `Role` is `ADMIN | AGENT | CLIENT` today. A merchant needs its own role so that the gateway and the merchant module can tell a merchant from a cardholder.
- **Request:** `POST /api/users` must accept `role: MERCHANT`. Who may create one is to be decided: ADMIN, or an AGENT of the acquiring bank.
- **Response:** `LoginResponse.role` and the JWT carry `MERCHANT`.
- **Notes:**
  - The merchant is then linked to its user through `MerchantResponse.ownerUserId` (used by MER-01).
  - **Status: implemented** in user-service (`Role.MERCHANT`, created by an ADMIN), and the gateway lets `MERCHANT` through on `/api/merchants/**` and `/api/terminals/**`.

---

## Not endpoints, but needed for HTTP mode

- **Gateway routes + CORS (CFL-60, P7 Mouad):**
  - `/api/acquirer/**`, `/api/terminal/**`, `/api/merchants/**`, `/api/terminals/**` → acquirer-service (8082)
  - CORS for `http://localhost:4200` and the Vercel domain
- **Ownership checks (P2 Mohamed):** every MER endpoint must check that `merchantId` belongs to `X-User-Id`. The frontend never sends a user id itself. **Status: implemented** for MER-01 to MER-06; a missing header returns `401 UNAUTHENTICATED` and a foreign merchant returns `403 FORBIDDEN`.
- **OTP retry semantics (P5 Btissam, with P3 Azar for the switch):**
  - The frontend expects a wrong code with attempts left to answer `OTP_REQUIRED` again (same `transactionId`), and the 3rd wrong code to answer `REFUSEE` + `OTP_INVALIDE`.
  - `common.yaml` does not list `OTP_REQUIRED -> OTP_REQUIRED` among the transitions yet. Please confirm or adjust.
