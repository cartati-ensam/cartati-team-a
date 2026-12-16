/**
 * Merchant module of acquirer-service (owner: P2 Mohamed), was merchant-service until ADR-0004.
 *
 * <p>Merchants and terminals today; then the merchant space: transaction list, refunds (refunded never above
 * captured, checked in the same local transaction), daily statement. It reads the payments through the payment
 * module's {@code service} package: no copy fed by events anymore.
 * Tables: merchants, terminals (migration V100 and up, in db/migration/merchant).
 *
 * <p>Other modules may call its {@code service} package only, never its repositories, entities or
 * controllers (checked by ModuleBoundariesTest).
 */
package com.cartati.acquirer.merchant;
