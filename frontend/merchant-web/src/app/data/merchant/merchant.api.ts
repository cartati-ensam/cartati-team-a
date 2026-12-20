import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map, switchMap, throwError } from 'rxjs';
import { environment } from '../../../environments/environment';
import { txReference } from '../../core/format';
import {
  DailyStatement,
  Merchant,
  MerchantDashboard,
  MerchantTransaction,
  MerchantTransactionDetail,
  Page,
  RefundRequest,
  StatementLine,
  Terminal,
  TransactionQuery
} from '../../core/models/merchant.model';
import { TransactionStatus } from '../../core/models/payment.model';
import { ALL_STATUSES } from '../../core/models/status';
import { mockDelay, mockError } from '../mock-delay';
import { MockStore } from '../mock-store';

/** acquirer-service, module merchant (P2 Mohamed): merchant space. */
export abstract class MerchantApi {
  /** The merchant of the logged-in MERCHANT user. */
  abstract me(): Observable<Merchant>;
  abstract terminals(merchantId: string): Observable<Terminal[]>;
  abstract dashboard(merchantId: string): Observable<MerchantDashboard>;
  abstract transactions(merchantId: string, query: TransactionQuery): Observable<Page<MerchantTransaction>>;
  abstract transaction(merchantId: string, transactionId: string): Observable<MerchantTransactionDetail>;
  /** Full or partial refund. The merchant module is the only owner of refunds (it calls switch /refunds). */
  abstract refund(merchantId: string, request: RefundRequest): Observable<MerchantTransactionDetail>;
  abstract statement(merchantId: string, date: string): Observable<DailyStatement>;
}

@Injectable()
export class HttpMerchantApi extends MerchantApi {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.gatewayBaseUrl}/api`;

  /** MER-01: the merchant whose ownerUserId is the caller (X-User-Id set by the gateway). */
  me(): Observable<Merchant> {
    return this.http.get<Merchant>(`${this.base}/merchants/me`);
  }

  /** Exists: GET /api/merchants/{merchantId}/terminals */
  terminals(merchantId: string): Observable<Terminal[]> {
    return this.http.get<Terminal[]>(`${this.base}/merchants/${merchantId}/terminals`);
  }

  /** MER-06: the whole dashboard in one call. */
  dashboard(merchantId: string): Observable<MerchantDashboard> {
    return this.http.get<MerchantDashboard>(`${this.base}/merchants/${merchantId}/dashboard`);
  }

  /** MER-02: filters left empty are not sent. */
  transactions(merchantId: string, query: TransactionQuery): Observable<Page<MerchantTransaction>> {
    let params = new HttpParams().set('page', query.page).set('size', query.size);
    for (const key of ['status', 'q', 'from', 'to', 'minMinor', 'maxMinor'] as const) {
      const value = query[key];
      if (value !== undefined && value !== '') {
        params = params.set(key, value);
      }
    }
    return this.http.get<Page<MerchantTransaction>>(`${this.base}/merchants/${merchantId}/transactions`, { params });
  }

  /** MER-03: one transaction with its timeline and refunds. */
  transaction(merchantId: string, transactionId: string): Observable<MerchantTransactionDetail> {
    return this.http.get<MerchantTransactionDetail>(`${this.base}/merchants/${merchantId}/transactions/${transactionId}`);
  }

  /**
   * MER-04 answers with the refund only: a refund refused by the bank comes back as 200 + REFUSEE and is shown
   * as an error; otherwise the transaction is read again (MER-03) for the new refundedMinor, refund line and timeline.
   */
  refund(merchantId: string, request: RefundRequest): Observable<MerchantTransactionDetail> {
    return this.http
      .post<RefundResult>(`${this.base}/merchants/transactions/${request.transactionId}/refund`, request)
      .pipe(
        switchMap((r) =>
          r.status === 'REFUSEE'
            ? throwError(() => refusedRefund(r.refusalCode))
            : this.transaction(merchantId, request.transactionId)
        )
      );
  }

  /** MER-05: the backend sends type PAYMENT / REFUND, the screen and the CSV show it in French. */
  statement(merchantId: string, date: string): Observable<DailyStatement> {
    return this.http
      .get<DailyStatement>(`${this.base}/merchants/${merchantId}/statements`, { params: { date } })
      .pipe(map((s) => ({ ...s, lines: s.lines.map((l) => ({ ...l, type: statementType(l.type) })) })));
  }
}

/** MER-04 response (MerchantRefundResponse), only what the client reads. */
interface RefundResult {
  status: string;
  refusalCode?: string | null;
}

/** Same shape as an HTTP error, so errorMessage() shows it like the others. */
function refusedRefund(refusalCode?: string | null) {
  const detail = `Remboursement refusé par la banque${refusalCode ? ` (${refusalCode})` : ''}.`;
  return { status: 200, error: { detail } };
}

const STATEMENT_TYPES: Record<string, StatementLine['type']> = { PAYMENT: 'Paiement', REFUND: 'Remboursement' };

function statementType(type: string): StatementLine['type'] {
  return STATEMENT_TYPES[type] ?? (type as StatementLine['type']);
}

const DAY_NAMES = ['Dim', 'Lun', 'Mar', 'Mer', 'Jeu', 'Ven', 'Sam'];
const sameDay = (iso: string, d: Date) => {
  const x = new Date(iso);
  return x.getFullYear() === d.getFullYear() && x.getMonth() === d.getMonth() && x.getDate() === d.getDate();
};

@Injectable()
export class MockMerchantApi extends MerchantApi {
  private readonly store = inject(MockStore);

  me(): Observable<Merchant> {
    return mockDelay(this.store.merchant);
  }

  terminals(): Observable<Terminal[]> {
    return mockDelay(this.store.terminals);
  }

  dashboard(): Observable<MerchantDashboard> {
    const txs = this.store.transactions;
    const today = new Date();
    const todays = txs.filter((t) => sameDay(t.createdAt, today));
    const collected = (list: MerchantTransactionDetail[]) =>
      list.filter((t) => ['AUTORISEE', 'CAPTUREE', 'REMBOURSEE'].includes(t.status)).reduce((s, t) => s + t.amountMinor, 0);
    const decided = todays.filter((t) => ['AUTORISEE', 'CAPTUREE', 'REMBOURSEE', 'REFUSEE', 'ANNULEE'].includes(t.status));
    const accepted = decided.filter((t) => t.status !== 'REFUSEE');
    const refundsToday = txs.flatMap((t) => t.refunds).filter((r) => sameDay(r.createdAt, today));
    const last7Days = Array.from({ length: 7 }, (_, i) => {
      const d = new Date(today);
      d.setDate(d.getDate() - (6 - i));
      // Older days are padded with a believable base volume so the chart is not empty.
      const base = [1240000, 1980000, 810000, 1420000, 1560000, 1570000, 0][i];
      return { day: DAY_NAMES[d.getDay()], date: d.toISOString(), amountMinor: base + collected(txs.filter((t) => sameDay(t.createdAt, d))) };
    });
    const yesterday = last7Days[5].amountMinor || 1;
    return mockDelay<MerchantDashboard>({
      revenueTodayMinor: collected(todays),
      revenueTrendPct: Math.round(((last7Days[6].amountMinor - yesterday) / yesterday) * 100),
      transactionsToday: todays.length,
      pendingToday: todays.filter((t) => t.status === 'EN_ATTENTE' || t.status === 'OTP_REQUIRED').length,
      acceptanceRatePct: decided.length ? Math.round((accepted.length / decided.length) * 1000) / 10 : 100,
      refundsTodayMinor: refundsToday.reduce((s, r) => s + r.amountMinor, 0),
      refundsTodayCount: refundsToday.length,
      last7Days,
      statusMix: ALL_STATUSES.map((status) => ({ status, count: todays.filter((t) => t.status === status).length })),
      latest: txs.slice(0, 10).map(toRow),
      activeTerminals: this.store.terminals.filter((t) => t.status === 'ACTIVE').length
    });
  }

  transactions(_merchantId: string, query: TransactionQuery): Observable<Page<MerchantTransaction>> {
    const q = query.q?.trim().toLowerCase();
    const filtered = this.store.transactions.filter((t) =>
      (!query.status || t.status === query.status) &&
      (!q || t.reference.toLowerCase().includes(q) || t.transactionId.includes(q)) &&
      (query.minMinor === undefined || t.amountMinor >= query.minMinor) &&
      (query.maxMinor === undefined || t.amountMinor <= query.maxMinor) &&
      (!query.from || t.createdAt >= query.from) &&
      (!query.to || t.createdAt <= query.to)
    );
    const start = query.page * query.size;
    return mockDelay<Page<MerchantTransaction>>({
      content: filtered.slice(start, start + query.size).map(toRow),
      totalElements: filtered.length,
      totalPages: Math.max(1, Math.ceil(filtered.length / query.size)),
      number: query.page,
      size: query.size
    });
  }

  transaction(_merchantId: string, transactionId: string): Observable<MerchantTransactionDetail> {
    const tx = this.store.find(transactionId);
    return tx ? mockDelay(tx) : mockError(404, 'NOT_FOUND', 'Transaction introuvable.');
  }

  refund(_merchantId: string, request: RefundRequest): Observable<MerchantTransactionDetail> {
    const tx = this.store.find(request.transactionId);
    if (!tx) {
      return mockError(404, 'NOT_FOUND', 'Transaction introuvable.');
    }
    if (tx.status !== 'CAPTUREE') {
      return mockError(409, 'INVALID_STATUS_TRANSITION', 'Seul un paiement encaissé peut être remboursé.');
    }
    if (request.amountMinor <= 0 || tx.refundedMinor + request.amountMinor > tx.capturedMinor) {
      return mockError(400, 'VALIDATION_ERROR', 'Le total remboursé ne peut pas dépasser le montant encaissé.');
    }
    const updated = this.store.addRefund(tx.transactionId, {
      refundId: request.refundId,
      reference: txReference(request.refundId, 'RF'),
      createdAt: new Date().toISOString(),
      type: tx.refundedMinor + request.amountMinor >= tx.capturedMinor ? 'TOTAL' : 'PARTIEL',
      status: 'AUTORISEE',
      amountMinor: request.amountMinor
    });
    return mockDelay(updated as MerchantTransactionDetail, 900);
  }

  statement(_merchantId: string, date: string): Observable<DailyStatement> {
    const day = new Date(`${date}T12:00:00`);
    const lines: StatementLine[] = [];
    for (const t of this.store.transactions) {
      if (sameDay(t.createdAt, day)) {
        const moved = ['CAPTUREE', 'AUTORISEE', 'REMBOURSEE'].includes(t.status);
        lines.push({ time: t.createdAt, reference: t.reference, type: 'Paiement', maskedPan: t.maskedPan, status: t.status, signedMinor: moved ? t.amountMinor : 0, amountMinor: t.amountMinor });
      }
      for (const r of t.refunds) {
        if (sameDay(r.createdAt, day)) {
          lines.push({ time: r.createdAt, reference: r.reference, type: 'Remboursement', maskedPan: t.maskedPan, status: 'REMBOURSEE', signedMinor: -r.amountMinor, amountMinor: r.amountMinor });
        }
      }
    }
    lines.sort((a, b) => a.time.localeCompare(b.time));
    const captured = lines.filter((l) => l.signedMinor > 0);
    const refunded = lines.filter((l) => l.signedMinor < 0);
    const capturedMinor = captured.reduce((s, l) => s + l.signedMinor, 0);
    const refundedMinor = -refunded.reduce((s, l) => s + l.signedMinor, 0);
    return mockDelay<DailyStatement>({
      date,
      capturedMinor,
      capturedCount: captured.length,
      refundedMinor,
      refundedCount: refunded.length,
      netMinor: capturedMinor - refundedMinor,
      lines
    });
  }
}

function toRow(t: MerchantTransactionDetail): MerchantTransaction {
  const { transactionId, reference, createdAt, maskedPan, terminalLabel, channel, status, refusalCode, amountMinor, currency, cardholderName } = t;
  return { transactionId, reference, createdAt, maskedPan, terminalLabel, channel, status: status as TransactionStatus, refusalCode, amountMinor, currency, cardholderName };
}
