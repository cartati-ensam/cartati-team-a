import { Injectable } from '@angular/core';
import { environment } from '../../environments/environment';
import { Merchant, MerchantTransactionDetail, Refund, StatusEvent, Terminal } from '../core/models/merchant.model';
import { RefusalCode, TransactionStatus } from '../core/models/payment.model';
import { txReference } from '../core/format';

/**
 * In-memory data shared by every mock service of merchant-web, so a payment made on the
 * terminal shows up in the merchant space, and a refund updates the statement.
 */
@Injectable({ providedIn: 'root' })
export class MockStore {
  readonly merchant: Merchant = {
    id: environment.defaultMerchantId,
    name: 'TechStore Casablanca',
    legalId: 'RC-CASA-482193',
    status: 'ACTIVE',
    ownerUserId: '9d3c1f0e-5a2b-4c8d-9e7f-1a2b3c4d5e6f',
    createdAt: '2026-12-11T09:00:00Z',
    code: 'MER-000142',
    legalName: 'TechStore SARL',
    mcc: '5732 · Électronique',
    address: 'Bd Zerktouni, Casablanca',
    contact: 'Mohamed · 06 23 45 67 89'
  };

  readonly terminals: Terminal[] = [
    { id: '33333333-3333-3333-3333-333333333301', merchantId: this.merchant.id, label: 'Caisse entrée', type: 'CARD', status: 'ACTIVE', createdAt: '2026-12-11T09:10:00Z', code: 'TPE-01' },
    { id: '33333333-3333-3333-3333-333333333302', merchantId: this.merchant.id, label: 'Caisse étage', type: 'CARD', status: 'ACTIVE', createdAt: '2026-12-11T09:11:00Z', code: 'TPE-02' },
    { id: environment.defaultTerminalId, merchantId: this.merchant.id, label: 'Démo soutenance (tablette)', type: 'CARD', status: 'ACTIVE', createdAt: '2026-12-11T09:12:00Z', code: 'TPE-03' },
    { id: '33333333-3333-3333-3333-3333333333a1', merchantId: this.merchant.id, label: 'Boutique en ligne (3-D Secure)', type: 'QR', status: 'ACTIVE', createdAt: '2026-12-11T09:13:00Z', code: 'WEB-01' },
    { id: '33333333-3333-3333-3333-333333333304', merchantId: this.merchant.id, label: 'Ancien terminal', type: 'CARD', status: 'BLOCKED', createdAt: '2026-12-11T09:14:00Z', code: 'TPE-04' }
  ];

  readonly transactions: MerchantTransactionDetail[] = buildTransactions();

  find(transactionId: string): MerchantTransactionDetail | undefined {
    return this.transactions.find((t) => t.transactionId === transactionId || t.reference === transactionId);
  }

  /** Called by the mock payment service so terminal payments appear in the merchant space. */
  upsertFromPayment(tx: { transactionId: string; status: TransactionStatus; amountMinor: number; maskedPan?: string; refusalCode?: RefusalCode; authorizationCode?: string; channel: 'ECOMMERCE' | 'TERMINAL' | 'WALLET_QR' }): void {
    const now = new Date().toISOString();
    const existing = this.find(tx.transactionId);
    const event: StatusEvent = { status: tx.status, at: now, detail: eventDetail(tx.status, tx.authorizationCode, tx.refusalCode) };
    if (existing) {
      if (existing.status !== tx.status) {
        existing.status = tx.status;
        existing.refusalCode = tx.refusalCode;
        existing.authorizationCode = tx.authorizationCode ?? existing.authorizationCode;
        if (tx.status === 'CAPTUREE') {
          existing.capturedMinor = existing.amountMinor;
        }
        existing.timeline.push(event);
      }
      return;
    }
    this.transactions.unshift({
      transactionId: tx.transactionId,
      reference: txReference(tx.transactionId),
      createdAt: now,
      maskedPan: tx.maskedPan ?? '497010******1234',
      terminalLabel: tx.channel === 'ECOMMERCE' ? 'Boutique en ligne' : 'TPE-03',
      channel: tx.channel,
      status: tx.status,
      refusalCode: tx.refusalCode,
      amountMinor: tx.amountMinor,
      currency: 'MAD',
      cardholderName: 'Salma Alaoui',
      authorizationCode: tx.authorizationCode,
      capturedMinor: 0,
      refundedMinor: 0,
      timeline: [{ status: 'EN_ATTENTE', at: now, detail: 'Demande envoyée au réseau' }, ...(tx.status === 'EN_ATTENTE' ? [] : [event])],
      refunds: []
    });
  }

  addRefund(transactionId: string, refund: Refund): MerchantTransactionDetail | undefined {
    const tx = this.find(transactionId);
    if (!tx) {
      return undefined;
    }
    tx.refunds.push(refund);
    tx.refundedMinor += refund.amountMinor;
    const full = tx.refundedMinor >= tx.capturedMinor;
    tx.timeline.push({
      status: full ? 'REMBOURSEE' : 'REFUND_PARTIAL',
      at: refund.createdAt,
      detail: `${formatShort(refund.amountMinor)} MAD · ${refund.reference}`
    });
    if (full) {
      tx.status = 'REMBOURSEE';
    }
    return tx;
  }
}

function formatShort(minor: number): string {
  return `${Math.floor(minor / 100).toString().replace(/\B(?=(\d{3})+(?!\d))/g, ' ')},${(minor % 100).toString().padStart(2, '0')}`;
}

function eventDetail(status: TransactionStatus, authCode?: string, refusal?: RefusalCode): string {
  switch (status) {
    case 'OTP_REQUIRED': return '3-D Secure demandé par la banque';
    case 'AUTORISEE': return `Code ${authCode ?? '—'} · montant réservé`;
    case 'REFUSEE': return `Refus de la banque émettrice${refusal ? ` · ${refusal}` : ''}`;
    case 'ANNULEE': return 'Autorisation libérée';
    case 'CAPTUREE': return 'Encaissée · incluse dans la compensation du soir';
    case 'REMBOURSEE': return 'Remboursement total';
    default: return 'Demande envoyée au réseau';
  }
}

/** ~40 realistic transactions over the last 7 days, every status and refusal code represented. */
function buildTransactions(): MerchantTransactionDetail[] {
  const today = new Date();
  today.setSeconds(0, 0);
  const at = (daysAgo: number, h: number, m: number) => {
    const d = new Date(today);
    d.setDate(d.getDate() - daysAgo);
    d.setHours(h, m);
    return d.toISOString();
  };
  const plus = (iso: string, sec: number) => new Date(new Date(iso).getTime() + sec * 1000).toISOString();
  const rows: [string, number, number, number, string, string, TransactionStatus, number, RefusalCode?][] = [
    ['7b6f9a0e-2c1d-4e8b-9a77-1f0c5d2e3a44', 0, 14, 32, '497010******1234', 'TPE-03', 'EN_ATTENTE', 123456],
    ['3c1d4e8b-9a77-4f0c-8d2e-3a447b6f9a0e', 0, 14, 18, '497010******5871', 'Boutique en ligne', 'OTP_REQUIRED', 8990],
    ['9a771f0c-5d2e-4a44-9b6f-9a0e2c1d4e8b', 0, 13, 55, '497020******0442', 'TPE-01', 'AUTORISEE', 34900],
    ['5d2e3a44-7b6f-4a0e-9c1d-4e8b9a771f0c', 0, 13, 40, '497010******9913', 'TPE-03', 'REFUSEE', 499900, 'SOLDE_INSUFFISANT'],
    ['1f0c5d2e-3a44-47b6-8f9a-0e2c1d4e8b9a', 0, 12, 11, '497010******1234', 'TPE-02', 'CAPTUREE', 1250],
    ['8b9a2c1d-4e8b-4a77-9f0c-5d2e3a447b6f', 0, 11, 47, '497030******2206', 'Boutique en ligne', 'CAPTUREE', 215000],
    ['4e8b9a77-1f0c-45d2-9e3a-447b6f9a0e2c', 0, 11, 2, '497010******7730', 'TPE-01', 'ANNULEE', 7500],
    ['2c1d4e8b-9a77-41f0-8c5d-2e3a447b6f9a', 0, 10, 36, '497010******5871', 'TPE-02', 'REMBOURSEE', 129900],
    ['6a0e7b6f-9a0e-42c1-8d4e-8b9a771f0c5d', 0, 10, 5, '497020******3318', 'Boutique en ligne', 'REFUSEE', 64000, 'SUSPICION_FRAUDE'],
    ['0c5d2e3a-447b-46f9-a0e2-c1d4e8b9a771', 0, 9, 41, '497010******1234', 'TPE-03', 'CAPTUREE', 4200],
    ['aa12f0c5-1111-4c2d-8e3f-123456789001', 1, 19, 20, '497010******8821', 'TPE-01', 'CAPTUREE', 23000],
    ['b7d3e1a9-2222-4c2d-8e3f-123456789002', 1, 18, 2, '497020******0442', 'Boutique en ligne', 'AUTORISEE', 108000],
    ['c1d4e8b9-3333-4c2d-8e3f-123456789003', 1, 17, 15, '497010******4410', 'TPE-02', 'REFUSEE', 15900, 'CARTE_BLOQUEE'],
    ['d2e3a447-4444-4c2d-8e3f-123456789004', 1, 15, 48, '497010******6052', 'TPE-03', 'REFUSEE', 89900, 'CARTE_EXPIREE'],
    ['e3a447b6-5555-4c2d-8e3f-123456789005', 1, 14, 3, '497030******7781', 'TPE-01', 'CAPTUREE', 129900],
    ['f447b6f9-6666-4c2d-8e3f-123456789006', 1, 11, 30, '497010******2290', 'Boutique en ligne', 'REFUSEE', 450000, 'PLAFOND_DEPASSE'],
    ['a0e2c1d4-7777-4c2d-8e3f-123456789007', 2, 18, 44, '497010******1234', 'Boutique en ligne', 'REFUSEE', 2990, 'OTP_INVALIDE'],
    ['b9a771f0-8888-4c2d-8e3f-123456789008', 2, 16, 10, '497020******9031', 'TPE-02', 'CAPTUREE', 64900],
    ['c5d2e3a4-9999-4c2d-8e3f-123456789009', 2, 12, 5, '497010******5871', 'TPE-03', 'REFUSEE', 18900, 'BANQUE_INDISPONIBLE'],
    ['d4e8b9a7-aaaa-4c2d-8e3f-12345678900a', 3, 17, 33, '497099******0001', 'Boutique en ligne', 'REFUSEE', 9900, 'CARTE_INCONNUE'],
    ['e8b9a771-bbbb-4c2d-8e3f-12345678900b', 3, 15, 20, '497010******3381', 'TPE-01', 'REFUSEE', 34900, 'CVV_INVALIDE'],
    ['f9a771f0-cccc-4c2d-8e3f-12345678900c', 3, 10, 2, '497030******2206', 'TPE-03', 'CAPTUREE', 349900],
    ['a771f0c5-dddd-4c2d-8e3f-12345678900d', 4, 19, 12, '497010******8821', 'TPE-02', 'CAPTUREE', 48900],
    ['b1f0c5d2-eeee-4c2d-8e3f-12345678900e', 4, 13, 45, '497020******0442', 'Boutique en ligne', 'CAPTUREE', 18900],
    ['c0c5d2e3-ffff-4c2d-8e3f-12345678900f', 5, 16, 30, '497010******1234', 'TPE-01', 'CAPTUREE', 89900],
    ['d5d2e3a4-1212-4c2d-8e3f-123456789010', 5, 11, 15, '497010******7730', 'TPE-03', 'ANNULEE', 12900],
    ['e2e3a447-1313-4c2d-8e3f-123456789011', 6, 18, 40, '497030******7781', 'Boutique en ligne', 'CAPTUREE', 499900],
    ['f3a447b6-1414-4c2d-8e3f-123456789012', 6, 9, 55, '497010******4410', 'TPE-02', 'CAPTUREE', 23900]
  ];
  return rows.map(([id, daysAgo, h, m, pan, terminal, status, amount, refusal]) => {
    const created = at(daysAgo, h, m);
    const authCode = ['AUTORISEE', 'CAPTUREE', 'REMBOURSEE', 'ANNULEE'].includes(status)
      ? id.replace(/-/g, '').slice(8, 14).toUpperCase()
      : undefined;
    const ecommerce = terminal === 'Boutique en ligne';
    const timeline: StatusEvent[] = [{ status: 'EN_ATTENTE', at: created, detail: 'Demande envoyée au réseau' }];
    if (ecommerce && status !== 'EN_ATTENTE') {
      timeline.push({ status: 'OTP_REQUIRED', at: plus(created, 1), detail: '3-D Secure demandé par la banque' });
    }
    if (status === 'REFUSEE') {
      timeline.push({ status: 'REFUSEE', at: plus(created, 2), detail: eventDetail('REFUSEE', undefined, refusal) });
    } else if (status !== 'EN_ATTENTE' && status !== 'OTP_REQUIRED') {
      timeline.push({ status: 'AUTORISEE', at: plus(created, ecommerce ? 39 : 2), detail: eventDetail('AUTORISEE', authCode) });
    }
    if (status === 'ANNULEE') {
      timeline.push({ status: 'ANNULEE', at: plus(created, 600), detail: eventDetail('ANNULEE') });
    }
    const captured = status === 'CAPTUREE' || status === 'REMBOURSEE';
    if (captured) {
      const capture = new Date(created);
      capture.setHours(23, 30, 0, 0);
      timeline.push({ status: 'CAPTUREE', at: capture.toISOString(), detail: eventDetail('CAPTUREE') });
    }
    const refunds: Refund[] = [];
    let refunded = 0;
    if (status === 'REMBOURSEE') {
      refunds.push({ refundId: `rf-${id}`, reference: txReference(id, 'RF'), createdAt: plus(created, 3600), type: 'TOTAL', status: 'AUTORISEE', amountMinor: amount });
      refunded = amount;
      timeline.push({ status: 'REMBOURSEE', at: plus(created, 3600), detail: `Remboursement total · ${txReference(id, 'RF')}` });
    }
    if (id.startsWith('8b9a2c1d')) {
      refunds.push({ refundId: `rf-${id}`, reference: 'RF-2C1D4E8B', createdAt: plus(created, 5400), type: 'PARTIEL', status: 'AUTORISEE', amountMinor: 50000 });
      refunded = 50000;
      timeline.push({ status: 'REFUND_PARTIAL', at: plus(created, 5400), detail: '500,00 MAD · RF-2C1D4E8B' });
    }
    return {
      transactionId: id,
      reference: txReference(id),
      createdAt: created,
      maskedPan: pan,
      terminalLabel: terminal,
      channel: ecommerce ? 'ECOMMERCE' : 'TERMINAL',
      status,
      refusalCode: refusal,
      amountMinor: amount,
      currency: 'MAD',
      cardholderName: 'Salma Alaoui',
      authorizationCode: authCode,
      capturedMinor: captured ? amount : 0,
      refundedMinor: refunded,
      timeline,
      refunds
    };
  });
}
