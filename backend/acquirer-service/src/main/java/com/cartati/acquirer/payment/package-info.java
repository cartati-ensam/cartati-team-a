/**
 * Payment module of acquirer-service (owner: P1 Hanane), was acquirer-service before ADR-0004.
 *
 * <p>Creates the payment and its transactionId, sends the authorization to the switch, keeps the status
 * (EN_ATTENTE when the switch does not answer in time, never accepted by default), the simulated terminal,
 * cancellation before capture, and publishes transaction.status.changed through its outbox.
 * Tables: payments, payment_status_history, outbox_events (migrations V1 to V99, in db/migration/payment).
 *
 * <p>Other modules may call its {@code service} package only, never its repositories, entities or
 * controllers (checked by ModuleBoundariesTest).
 */
package com.cartati.acquirer.payment;
