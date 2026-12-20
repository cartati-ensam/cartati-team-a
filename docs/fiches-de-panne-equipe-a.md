# Fiches de panne — Équipe A (CFL-100)

> Périmètre : `acquirer-service` (port 8082), modules **payment** (P1 Hanane) et **merchant** (P2 Mohamed).
> Sources : `contracts/switch-service.provides-to.teacher.yaml` (4 pannes injectées), `docs/conventions.md`
> (traçage), `docs/reference/statuts-et-codes-de-refus.md`, et le code de `acquirer-service`.
>
> Une fiche par panne. Les quatre premières correspondent exactement aux quatre `FaultType` du contrat
> professeur. La fiche 5 couvre le défaut propre à A : absence de réponse du switch dans le délai A.

## 1. Procédure commune de capture

1. Se connecter en tant qu'`ENSEIGNANT` et activer une panne via la passerelle :

   ```bash
   curl -X PUT http://localhost:8080/api/admin/fault-mode/BANQUE_LENTE \
     -H "Authorization: Bearer $TOKEN" \
     -H 'Content-Type: application/json' \
     -d '{"enabled":true,"delayMs":4000}'
   ```

2. Faire un paiement avec la carte de test `497010******1234`. Noter le `transactionId` renvoyé :

   ```bash
   TX=<transactionId>
   MID=<merchantId>
   ```

3. Capturer les logs A (le `txn=` vient du MDC ; aucun PAN en clair, CVV ou OTP ne doit apparaître) :

   ```bash
   docker compose --env-file .env logs -f acquirer-service | grep "$TX"
   ```

   Format de ligne attendu (`application.yml`) :

   ```text
   %5p [acquirer-service,traceId=<id>,spanId=<id>,txn=<transactionId>] ...
   ```

4. Capturer les logs des services fautifs :

   ```bash
   docker compose --env-file .env logs -f switch-service | grep -E "$TX|fault="
   docker compose --env-file .env logs -f issuer-service | grep "$TX"
   ```

   **Important : A ne journalise jamais `fault=<TYPE>`.** Le marqueur est posé par B (et éventuellement C).
   Dans les logs A, on voit seulement la conséquence : `status=REFUSEE refusalCode=BANQUE_INDISPONIBLE`
   ou `status=AUTORISEE`, et l'événement `transaction.status.changed` publié.

5. Capturer la trace dans Zipkin (<http://localhost:9411>) :

   - Extraire `traceId=<id>` d'une ligne de log A, puis **Run Query** avec ce `traceId` ;
   - si le tag est disponible sur l'environnement commun, utiliser `tagQuery` avec
     `transactionId=<transactionId>` (convention CFL-54) ;
   - ouvrir le détail de la trace : une ligne par service, avec sa durée. Une ligne rouge = erreur, une
     ligne longue = timeout ;
   - sauvegarder la vue détaillée de la trace, pas seulement la liste des traces.

6. Remettre l'environnement propre après chaque fiche :

   ```bash
   curl -X DELETE http://localhost:8080/api/admin/fault-mode -H "Authorization: Bearer $TOKEN"
   ```

### Nommage des captures à joindre

```text
captures/CFL-100-BANQUE_LENTE-acquirer-logs.png
captures/CFL-100-BANQUE_LENTE-switch-logs.png
captures/CFL-100-BANQUE_LENTE-zipkin.png
```

Remplacer `BANQUE_LENTE` par le type de panne. Pour la fiche 5, utiliser `TIMEOUT-A-SWITCH`.

---

## Fiche 1 — BANQUE_LENTE

| Champ | Valeur |
|---|---|
| Panne | `BANQUE_LENTE` (`delayMs` par défaut : 4000 ms) |
| Injection | `PUT /api/admin/fault-mode/BANQUE_LENTE` avec `{"enabled":true,"delayMs":4000}` |
| Cause côté B/C | Le switch attend avant d'appeler l'émetteur ; le délai dépasse le budget de 3 s, puis le switch envoie un reversal. |
| Ce que fait A | Reçoit `200` du switch avec `status=REFUSEE`, `refusalCode=BANQUE_INDISPONIBLE`. Applique la décision, n'accepte **jamais** par défaut, n'envoie **aucune capture**, publie `transaction.status.changed` avec `status=REFUSEE`. Le module merchant projette la transaction en `REFUSEE`. |
| Résultat client | `REFUSEE` / `BANQUE_INDISPONIBLE`. Aucun débit retenu chez l'émetteur après reversal. |

### Capture logs A

```text
INFO  [acquirer-service,...,txn=<TX>] c.c.a.p.s.PaymentService : Created acquirer transaction status=EN_ATTENTE amount=42.00 MAD pan=497010******1234
INFO  [acquirer-service,...,txn=<TX>] c.c.a.p.s.PaymentService : Switch decision applied status=REFUSEE refusalCode=BANQUE_INDISPONIBLE amount=42.00 MAD
INFO  [acquirer-service,...,txn=<TX>] c.c.a.p.m.OutboxPublisher : Published outbox event id=<eventId> type=transaction.status.changed
INFO  [acquirer-service,...,txn=<TX>] c.c.a.m.m.TransactionStatusChangedConsumer : Projected transaction txn=<TX> merchant=<MID> status=REFUSEE sequence=<n>
```

### Capture logs B / C

```text
WARN  [switch-service,...,txn=<TX>] ... : fault=BANQUE_LENTE applied to issuer authorization
WARN  [switch-service,...,txn=<TX>] ... : fault=BANQUE_LENTE interrupted by the issuer timeout
WARN  [switch-service,...,txn=<TX>] ... : issuer-service authorization timed out; sending reversal
INFO  [issuer-service,...,txn=<TX>] ... : Paiement annulé : 4200 centimes libérés
```

### Capture Zipkin

La trace doit montrer, dans cet ordre :

```text
gateway → acquirer-service POST /api/acquirer/payments
        → switch-service POST /api/switch/authorizations
             → issuer-service authorize        (longue, ≈ 3 s puis timeout)
             → issuer-service reversal         (libère le montant)
```

Le span `acquirer-service` se termine avant le délai A de 5 s parce que B répond `REFUSEE`.

---

## Fiche 2 — BANQUE_INDISPONIBLE

| Champ | Valeur |
|---|---|
| Panne | `BANQUE_INDISPONIBLE` |
| Injection | `PUT /api/admin/fault-mode/BANQUE_INDISPONIBLE` avec `{"enabled":true}` |
| Cause côté B/C | Le switch n'appelle pas du tout l'émetteur. |
| Ce que fait A | Reçoit immédiatement `REFUSEE` / `BANQUE_INDISPONIBLE`, applique la décision, ne capture pas, publie l'événement de statut ; la projection merchant passe en `REFUSEE`. |
| Résultat client | `REFUSEE` / `BANQUE_INDISPONIBLE`, sans aucun appel à l'émetteur. |

### Capture logs A

```text
INFO  [acquirer-service,...,txn=<TX>] c.c.a.p.s.PaymentService : Created acquirer transaction status=EN_ATTENTE amount=42.00 MAD pan=497010******1234
INFO  [acquirer-service,...,txn=<TX>] c.c.a.p.s.PaymentService : Switch decision applied status=REFUSEE refusalCode=BANQUE_INDISPONIBLE amount=42.00 MAD
INFO  [acquirer-service,...,txn=<TX>] c.c.a.p.m.OutboxPublisher : Published outbox event id=<eventId> type=transaction.status.changed
INFO  [acquirer-service,...,txn=<TX>] c.c.a.m.m.TransactionStatusChangedConsumer : Projected transaction txn=<TX> merchant=<MID> status=REFUSEE sequence=<n>
```

### Capture logs B

```text
WARN  [switch-service,...,txn=<TX>] ... : fault=BANQUE_INDISPONIBLE applied to issuer authorization
WARN  [switch-service,...,txn=<TX>] ... : fault=BANQUE_INDISPONIBLE: issuer call skipped
```

Aucun log d'autorisation côté `issuer-service` : c'est le point à faire apparaître dans la capture.

### Capture Zipkin

```text
gateway → acquirer-service POST /api/acquirer/payments
        → switch-service POST /api/switch/authorizations   (court)
```

Aucun span `issuer-service`. Le span switch est nettement plus court que celui de `BANQUE_LENTE`.

---

## Fiche 3 — REPONSE_PERDUE

| Champ | Valeur |
|---|---|
| Panne | `REPONSE_PERDUE` |
| Injection | `PUT /api/admin/fault-mode/REPONSE_PERDUE` avec `{"enabled":true}` |
| Cause côté B/C | L'émetteur reçoit l'autorisation (et peut débiter), mais le switch jette sa réponse. Le fallback timeout déclenche un reversal. |
| Ce que fait A | Ne voit **jamais** l'`AUTORISEE` perdue : il reçoit seulement `REFUSEE` / `BANQUE_INDISPONIBLE`. Il n'accepte pas par défaut, ne capture pas, publie `status=REFUSEE`. La projection merchant passe en `REFUSEE`. |
| Résultat client | `REFUSEE` / `BANQUE_INDISPONIBLE`. Le reversal prouve qu'aucun argent n'est perdu. |

### Capture logs A

```text
INFO  [acquirer-service,...,txn=<TX>] c.c.a.p.s.PaymentService : Created acquirer transaction status=EN_ATTENTE amount=42.00 MAD pan=497010******1234
INFO  [acquirer-service,...,txn=<TX>] c.c.a.p.s.PaymentService : Switch decision applied status=REFUSEE refusalCode=BANQUE_INDISPONIBLE amount=42.00 MAD
INFO  [acquirer-service,...,txn=<TX>] c.c.a.p.m.OutboxPublisher : Published outbox event id=<eventId> type=transaction.status.changed
INFO  [acquirer-service,...,txn=<TX>] c.c.a.m.m.TransactionStatusChangedConsumer : Projected transaction txn=<TX> merchant=<MID> status=REFUSEE sequence=<n>
```

### Capture logs B / C

```text
WARN  [switch-service,...,txn=<TX>] ... : fault=REPONSE_PERDUE applied to issuer authorization
WARN  [switch-service,...,txn=<TX>] ... : fault=REPONSE_PERDUE: issuer response discarded
WARN  [switch-service,...,txn=<TX>] ... : issuer-service authorization timed out; sending reversal
INFO  [issuer-service,...,txn=<TX>] ... : Montant réservé sur le compte : 4200 centimes
INFO  [issuer-service,...,txn=<TX>] ... : Paiement annulé : 4200 centimes libérés
```

### Capture Zipkin

```text
gateway → acquirer-service POST /api/acquirer/payments
        → switch-service POST /api/switch/authorizations
             → issuer-service authorize        (présent, réponse perdue par B)
             → issuer-service reversal         (présent, même transactionId)
```

Le point clé de la capture : le span `issuer-service authorize` existe alors que A affiche `REFUSEE`.

---

## Fiche 4 — MESSAGE_DUPLIQUE

| Champ | Valeur |
|---|---|
| Panne | `MESSAGE_DUPLIQUE` |
| Injection | `PUT /api/admin/fault-mode/MESSAGE_DUPLIQUE` avec `{"enabled":true}` |
| Cause côté B/C | Le switch envoie deux fois la même autorisation à l'émetteur avec le même `transactionId`. L'émetteur est idempotent (CFL-89) : un seul débit. |
| Ce que fait A | Reçoit une seule décision `AUTORISEE` du switch, l'applique une seule fois ; si le client réessaie avec la même `idempotencyKey`, il renvoie la réponse stockée sans rappeler le switch. Si un doublon d'événement arrive côté merchant, le consommateur l'ignore (`processed_events` + `sequence`). |
| Résultat client | `AUTORISEE` avec un seul `authorizationCode`. Aucun double débit, aucun doublon dans la liste merchant. |

### Capture logs A

```text
INFO  [acquirer-service,...,txn=<TX>] c.c.a.p.s.PaymentService : Created acquirer transaction status=EN_ATTENTE amount=42.00 MAD pan=497010******1234
INFO  [acquirer-service,...,txn=<TX>] c.c.a.p.s.PaymentService : Switch decision applied status=AUTORISEE refusalCode=null amount=42.00 MAD
INFO  [acquirer-service,...,txn=<TX>] c.c.a.p.m.OutboxPublisher : Published outbox event id=<eventId> type=transaction.status.changed
INFO  [acquirer-service,...,txn=<TX>] c.c.a.m.m.TransactionStatusChangedConsumer : Projected transaction txn=<TX> merchant=<MID> status=AUTORISEE sequence=<n>
```

Si la capture inclut un nouvel essai du client avec la même clé :

```text
INFO  [acquirer-service,...,txn=<TX>] c.c.a.p.s.PaymentService : Idempotent duplicate request: returning stored payment status=AUTORISEE amount=42.00 MAD
```

Si la capture inclut un événement RabbitMQ dupliqué (log en `DEBUG`) :

```text
DEBUG [acquirer-service,...,txn=<TX>] c.c.a.m.m.TransactionStatusChangedConsumer : Duplicate event ignored eventId=<eventId> txn=<TX>
```

### Capture logs B / C

```text
WARN  [switch-service,...,txn=<TX>] ... : fault=MESSAGE_DUPLIQUE applied to issuer authorization
INFO  [issuer-service,...,txn=<TX>] ... : Montant réservé sur le compte : 4200 centimes
INFO  [issuer-service,...,txn=<TX>] ... : Demande en double : réponse enregistrée renvoyée (status=AUTORISEE)
```

### Capture Zipkin

```text
gateway → acquirer-service POST /api/acquirer/payments
        → switch-service POST /api/switch/authorizations
             → issuer-service authorize  (premier appel)
             → issuer-service authorize  (deuxième appel, même transactionId)
```

Le span A ne contient qu'un seul appel au switch et qu'une seule décision appliquée.

---

## Fiche 5 — TIMEOUT A → SWITCH (défaut propre à A)

| Champ | Valeur |
|---|---|
| Panne | Aucune réponse du switch dans `SWITCH_TIMEOUT_MS` (5000 ms par défaut). Ce n'est **pas** un `FaultType` injecté par B. |
| Simulation | Arrêter `switch-service` ou retarder sa réponse au-delà de 5 s. |
| Ce que fait A | `PaymentService` intercepte `RestClientException`, conserve le paiement en `EN_ATTENTE` (jamais accepté par défaut) et répond `201` avec `status=EN_ATTENTE`. `PendingPaymentPoller` interroge le switch toutes les 3 s ; dès qu'une décision finale est disponible, il l'applique et publie l'événement. |
| Résultat client | `EN_ATTENTE` immédiatement, puis `REFUSEE`/`AUTORISEE` au polling suivant si le switch a finalement répondu. |

### Capture logs A

```text
WARN  [acquirer-service,...,txn=<TX>] c.c.a.p.s.PaymentService : Switch call failed or timed out; payment remains EN_ATTENTE: <message>
INFO  [acquirer-service,...,txn=<TX>] c.c.a.p.s.PaymentService : Polled switch: payment still EN_ATTENTE
INFO  [acquirer-service,...,txn=<TX>] c.c.a.p.s.PaymentService : Polled switch decision applied status=REFUSEE refusalCode=BANQUE_INDISPONIBLE
```

Si le polling échoue aussi :

```text
WARN  [acquirer-service,...,txn=<TX>] c.c.a.p.client.SwitchClient : Failed to poll switch status: <message>
```

### Capture Zipkin

```text
gateway → acquirer-service POST /api/acquirer/payments   (≈ 5 s, sans span switch abouti)
```

Puis, sur les appels suivants :

```text
acquirer-service PendingPaymentPoller → switch-service GET /api/switch/authorizations/{transactionId}
```

---

## Definition of Done — CFL-100

| Élément | État |
|---|---|
| Une fiche par panne | Fait : 4 fiches `FaultType` + 1 fiche timeout A |
| Captures logs et traçage | À joindre sur l'environnement commun selon le nommage ci-dessus |
| Code relu | À cocher avec le lien de la PR |
| Tests verts | Fait : `./mvnw -B -pl acquirer-service -am verify` → `BUILD SUCCESS`, 38 tests, 0 échec, 0 erreur |
| Contrat respecté | Fait : statuts et codes repris de `switch-service.provides-to.teacher.yaml` et `common.yaml` |
| Déployé sur l'environnement commun | À cocher après `docker compose pull && docker compose up -d` |
| Ticket CFL-100 mis à jour | À cocher après ajout des captures et du lien de PR |

> Écart de traçage à vérifier sur l'environnement commun : `acquirer-service` pose bien `txn=<transactionId>`
> dans ses logs et transmet `X-Transaction-Id` au switch, mais son `application.yml` ne déclare pas encore
> `management.tracing.baggage`/`tag-fields` comme dans `docs/conventions.md`. Tant que ce n'est pas corrigé,
> la capture Zipkin doit utiliser le `traceId` du log ; la recherche par `transactionId` est la cible CFL-54.
