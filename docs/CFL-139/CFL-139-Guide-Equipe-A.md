# CFL-139 — Guide de Soutenance & Questions Croisées (Équipe A)

> **Objectif du ticket `CFL-139`** : Chaque membre de l'Équipe A sait expliquer :
> 1. Un **extrait concret du code de l'Équipe A** (`acquirer-service` : modules `payment` + `merchant`).
> 2. Le **parcours complet d'un paiement chez une autre équipe** (Équipe B `switch-service` + Équipe C `issuer-service`).
> 3. Répondre aux **questions croisées** sans point faible.

---

## Partie 1 — Expliquer un extrait du code de l'Équipe A (`acquirer-service`)

Depuis l'ADR-0004, `acquirer-service` (port `8082`) regroupe deux modules dans un seul service Spring Boot :
- **`payment`** (P1 — Hanane) : création/autorisation des paiements, polling `EN_ATTENTE`, capture (`AUTORISEE → CAPTUREE`), annulation (`ANNULEE`), outbox RabbitMQ.
- **`merchant`** (P2 — Mohamed) : gestion des commerçants, terminaux, relevés, et remboursements (`refund`).

### Extrait clé à présenter : `PaymentService.createTransaction(...)`

Fichier : `backend/acquirer-service/src/main/java/com/cartati/acquirer/payment/service/PaymentService.java`

```java
public PaymentResponse createTransaction(CreatePaymentRequest request) {
    Money amount = Money.ofMinor(request.amountMinor(), request.currency());
    Instant now = Instant.now();

    ResolvedPayment resolved = resolveOrCreatePayment(request, amount, now);
    Payment payment = resolved.payment();
    TransactionMdc.set(payment.getTransactionId());

    if (!resolved.createdNow()) {
        boolean otpResubmission = payment.getStatus() == TransactionStatus.OTP_REQUIRED
                && request.otp() != null && !request.otp().isBlank();
        if (!otpResubmission) {
            return PaymentResponse.from(payment, request.currency());
        }
    }

    SwitchAuthorizationRequest switchReq = new SwitchAuthorizationRequest(
            payment.getTransactionId(), amount.amountMinor(), amount.currencyCode(),
            request.pan(), request.expiry(), request.cvv(), request.otp(),
            request.channel() != null ? request.channel() : DEFAULT_CHANNEL,
            request.merchantId().toString(),
            request.merchantCountry() != null ? request.merchantCountry() : DEFAULT_COUNTRY,
            DateTimes.format(now));

    try {
        SwitchAuthorizationResponse switchRes = switchClient.authorize(switchReq);
        if (switchRes == null || switchRes.status() == null) {
            return PaymentResponse.from(payment, request.currency());
        }
        Payment updated = store.applyDecision(
                payment.getTransactionId(), switchRes.status(),
                switchRes.refusalCode(), switchRes.authorizationCode(),
                request.currency(), Instant.now());
        return PaymentResponse.from(updated, request.currency(), switchRes.authorizationCode());
    } catch (RestClientException ex) {
        // Règle P1 : jamais accepté par défaut -> reste EN_ATTENTE
        return PaymentResponse.from(payment, request.currency());
    }
}
```

### Les 5 points à expliquer sur cet extrait

1. **Montants en centimes (`long`)** : `Money.ofMinor(request.amountMinor(), request.currency())` — jamais de `double`/`float` pour éviter les erreurs d'arrondi financier.
2. **Idempotence + cas OTP** : `resolveOrCreatePayment(...)` cherche d'abord par `transactionId` ou `idempotencyKey`.
   - Si le paiement existe déjà avec les mêmes données et que ce n'est **pas** une resoumission d'OTP, on renvoie la réponse déjà enregistrée sans rappeler le switch.
   - Si les données diffèrent (ex. autre montant avec le même `transactionId`), `assertSamePaymentRequest` lève `IdempotencyConflictException` (`409`).
   - Si le paiement était `OTP_REQUIRED` et qu'un `otp` est fourni, on laisse passer la resoumission avec le **même `transactionId`**.
3. **Isolation des transactions DB (`PaymentTransactionStore`)** : on crée le paiement en base (`EN_ATTENTE`) **avant** l'appel HTTP au switch, puis on ferme la transaction SQL. On ne garde jamais une connexion PostgreSQL bloquée pendant un appel réseau.
4. **Sécurité / Timeout à 5 s (`SwitchClientConfig` + `catch (RestClientException)`)** :
   - `SwitchClient` utilise un `RestClient` avec `readTimeout = 5000 ms` (`switch.timeout-ms: 5000`).
   - Si le switch ne répond pas à temps, le paiement **reste `EN_ATTENTE`** (jamais `AUTORISEE` par défaut). Ensuite `PendingPaymentPoller` (toutes les 3 s) interroge `GET /api/switch/authorizations/{transactionId}` jusqu'à obtenir la décision finale.
5. **Traçabilité & Données sensibles** : `TransactionMdc.set(transactionId)` et le header `X-Transaction-Id` (`TransactionIdMdcFilter.HEADER`) propagent le même `transactionId` dans les logs et Zipkin. En base (`payments`), on ne stocke **jamais** le PAN en clair, ni le CVV, ni l'OTP — uniquement `card_bin` (6 chiffres) et `pan_masked`.

---

## Partie 2 — Le parcours d'un paiement chez une autre équipe (Équipe B + Équipe C)

### Rôle de l'Équipe B (`switch-service`, port `8084`)
Quand `acquirer-service` appelle `POST /api/switch/authorizations`, le **switch** :
1. Reçoit la demande d'autorisation, vérifie l'idempotence côté switch et applique les règles de routage (BIN de la carte vers la banque émettrice).
2. Applique un **timeout de 3 s** vers l'émetteur (inférieur aux 5 s de l'acquéreur — ADR-0002).
3. Si l'émetteur ne répond pas dans les 3 s, le switch considère l'appel échoué, envoie automatiquement un **reversal** (`POST .../reversal` avec retry) à l'émetteur et renvoie `REFUSEE` + `BANQUE_INDISPONIBLE`.
4. Expose aussi `GET /api/switch/authorizations/{transactionId}` (pour le polling de l'acquéreur), `/capture`, `/reversal`, et `/api/switch/refunds`.

### Rôle de l'Équipe C (`issuer-service`, port `8087`, module `authorization`)
Fichier clé : `cartati-team-c/backend/issuer-service/src/main/java/com/cartati/issuer/authorization/service/AuthorizationService.java`

Lorsque `switch-service` appelle `issuer-service`, la décision suit **7 étapes précises** :

| Étape | Action dans `AuthorizationService` | Résultat si problème |
| :--- | :--- | :--- |
| **1. Idempotence** | Vérifie si `transactionId` a déjà une décision | Mêmes données → réponse stockée ; données différentes → `409` ; `OTP_REQUIRED` + `otp` → étape 4 |
| **2. Vérification carte (`card-service`)** | Appel HTTP **avant** toute transaction SQL | `card-service` indisponible → `BANQUE_INDISPONIBLE` ; carte bloquée/expirée → code de refus renvoyé |
| **3. Canal (`channel`)** | Si `ECOMMERCE` (sans OTP) : génère un code, stocke son **hash** (jamais en clair) | Répond `OTP_REQUIRED` sans rien débiter |
| **4. Vérification OTP** | Verrouille l'autorisation (`SELECT ... FOR UPDATE`), compare le hash | Code expiré ou max tentatives atteint → `OTP_INVALIDE` |
| **5. Décision sous verrou compte** | Verrouille le compte (`SELECT ... FOR UPDATE`), vérifie devise, plafonds jour/mois (`DailySpend`), et solde disponible (`balance - hold`) | Devise ou solde insuffisant → `SOLDE_INSUFFISANT` ; plafond dépassé → `PLAFOND_DEPASSE` |
| **6. Réservation & Outbox** | Si OK : augmente `hold`, écrit une ligne `DEBIT` dans `LedgerEntry`, met à jour `DailySpend`, écrit `card.operation.recorded` dans `outbox_events` | Décision finale **`AUTORISEE`** + `authorizationCode` |
| **7. Garantie `< 2 s`** | `lock-timeout` de `500 ms` sur les verrous SQL | Verrou trop long → `rollback` complet, rien débité, `REFUSEE` + `BANQUE_INDISPONIBLE` |

---

## Partie 3 — Questions croisées fréquentes (et réponses courtes)

1. **Pourquoi les timeouts sont-ils imbriqués (2 s émetteur < 3 s switch < 5 s acquéreur) ?**
   Pour laisser le temps à chaque couche de réagir proprement : l'émetteur répond en `< 2 s` ; si ce n'est pas le cas, le switch coupe à `3 s`, envoie le reversal, et a encore `2 s` de marge pour répondre à l'acquéreur avant son timeout de `5 s`.

2. **Pourquoi `EN_ATTENTE` à 5 s et jamais `AUTORISEE` par défaut ?**
   Si l'acquéreur n'a pas reçu de réponse, la banque a peut-être refusé ou déjà réservé les fonds. Accepter par défaut serait une faille financière ; refuser définitivement sans vérifier créerait une désynchronisation. L'acquéreur met `EN_ATTENTE` et fait du polling via `PendingPaymentPoller`.

3. **Quelle est la différence entre `Annuler` (`/cancel`) et `Rembourser` (`/refund`) ?**
   - `/cancel` (void) : uniquement **avant capture** (`AUTORISEE → ANNULEE`). Envoie un **reversal** au switch pour libérer le `hold` du porteur.
   - `/refund` : uniquement **après capture** (`CAPTUREE → REMBOURSEE` quand le total remboursé = montant capturé). Crédite le porteur via `refundId` idempotent.

4. **Comment l'acquéreur empêche-t-il un commerçant d'annuler le paiement d'un autre commerçant ?**
   Dans `PaymentService.cancelTransaction(transactionId, callerUserId)`, on vérifie que le header `X-User-Id` est présent (`401` sinon) et que le `merchantId` associé à `callerUserId` correspond bien au `merchantId` du paiement (`403` sinon).

5. **Pourquoi utiliser une table `outbox_events` au lieu d'envoyer directement à RabbitMQ ?**
   Pour garantir la cohérence atomique : le changement de statut dans `payments` et l'événement dans `outbox_events` sont enregistrés dans la **même transaction PostgreSQL**. Si RabbitMQ est temporairement indisponible, l'événement n'est pas perdu et sera publié ensuite par le relay.

---

## Partie 4 — Checklist pour valider `CFL-139`
- [ ] Chaque membre de l'Équipe A a présenté son extrait de code et le parcours chez Équipe B/C lors de la session croisée.
- [ ] Les points faibles identifiés ont été corrigés et les tests passent (`./mvnw -B -pl acquirer-service -am verify`).
- [ ] Le ticket Jira `CFL-139` est mis à jour avec le compte-rendu et passé à **Done**.
