# Stubs

WireMock mappings that imitate the **switch** (`http://localhost:9001`) from the approved `acquirer-switch.yaml` contract.

```bash
docker compose -f stubs/docker-compose.stubs.yml up -d
```

## Scenarios (`POST /api/switch/authorizations`)

| `amountMinor` | Scenario | Response |
|---|---|---|
| `1001` | Refused | `REFUSEE` / `SOLDE_INSUFFISANT` |
| `1002` | Refused | `REFUSEE` / `CARTE_BLOQUEE` |
| `1003` | Refused | `REFUSEE` / `CARTE_EXPIREE` |
| `1004` | Refused | `REFUSEE` / `PLAFOND_DEPASSE` |
| `1005` | Refused | `REFUSEE` / `OTP_INVALIDE` |
| `1006` | Refused | `REFUSEE` / `SUSPICION_FRAUDE` |
| `1007` | Refused | `REFUSEE` / `BANQUE_INDISPONIBLE` |
| `1008` | Refused | `REFUSEE` / `CVV_INVALIDE` |
| `1009` | Refused | `REFUSEE` / `CARTE_INCONNUE` |
| `8888` (without `otp`) | 3-D Secure step 1 | `OTP_REQUIRED` |
| `9999` | Slow response | `AUTORISEE` after `6000 ms` (> 5 s acquirer timeout) |
| any other value | Default approved | `AUTORISEE` (`A1B2C3`) |

## Other endpoints

- `GET /api/switch/authorizations/{transactionId}` → `AUTORISEE` (`POLL01`)
- `POST /api/switch/authorizations/{transactionId}/reversal` → `ANNULEE`
- `POST /api/switch/refunds` → `REMBOURSEE`

Keep these mappings in sync with `contracts.version` in `pom.xml` (regenerate when `contracts-v1.0` is tagged).
