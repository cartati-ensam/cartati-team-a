import { RefusalCode, TransactionStatus } from './payment.model';

/** acquirer-service, module merchant: MerchantResponse (contracts/merchant-service.yaml). */
export interface Merchant {
  id: string;
  name: string;
  legalId: string;
  status: 'ACTIVE' | 'SUSPENDED';
  ownerUserId?: string;
  createdAt: string;
  /** Display-only fields, not in the contract yet (mock data). */
  code?: string;
  legalName?: string;
  mcc?: string;
  address?: string;
  contact?: string;
}

/** acquirer-service, module merchant: TerminalResponse. */
export interface Terminal {
  id: string;
  merchantId: string;
  label: string;
  type: 'CARD' | 'QR';
  status: 'ACTIVE' | 'BLOCKED';
  createdAt: string;
  /** Short code printed on the device, e.g. TPE-03 (display only). */
  code?: string;
}

/** One row of the merchant transaction list (MISSING-ENDPOINT MER-02). */
export interface MerchantTransaction {
  transactionId: string;
  reference: string;
  createdAt: string;
  maskedPan: string;
  terminalLabel: string;
  channel: 'ECOMMERCE' | 'TERMINAL' | 'WALLET_QR';
  status: TransactionStatus;
  refusalCode?: RefusalCode;
  amountMinor: number;
  currency: string;
  cardholderName?: string;
}

export interface StatusEvent {
  status: TransactionStatus | 'REFUND_PARTIAL';
  at: string;
  detail: string;
}

export interface Refund {
  refundId: string;
  reference: string;
  createdAt: string;
  type: 'TOTAL' | 'PARTIEL';
  status: TransactionStatus;
  amountMinor: number;
}

/** Transaction detail with timeline and refunds (MISSING-ENDPOINT MER-03). */
export interface MerchantTransactionDetail extends MerchantTransaction {
  authorizationCode?: string;
  capturedMinor: number;
  refundedMinor: number;
  timeline: StatusEvent[];
  refunds: Refund[];
  /** CFL-170: refund without a certain answer from the bank, to send again unchanged. */
  pendingRefund?: { refundId: string; amountMinor: number };
}

export interface TransactionQuery {
  status?: TransactionStatus;
  q?: string;
  minMinor?: number;
  maxMinor?: number;
  from?: string;
  to?: string;
  page: number;
  size: number;
}

export interface Page<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  number: number;
  size: number;
}

/** MISSING-ENDPOINT MER-06 */
export interface MerchantDashboard {
  revenueTodayMinor: number;
  revenueTrendPct: number;
  transactionsToday: number;
  pendingToday: number;
  acceptanceRatePct: number;
  refundsTodayMinor: number;
  refundsTodayCount: number;
  last7Days: { day: string; date: string; amountMinor: number }[];
  statusMix: { status: TransactionStatus; count: number }[];
  latest: MerchantTransaction[];
  activeTerminals: number;
}

/** MISSING-ENDPOINT MER-05 */
export interface StatementLine {
  time: string;
  reference: string;
  type: 'Paiement' | 'Remboursement';
  maskedPan: string;
  status: TransactionStatus;
  /** Signed: positive = collected, negative = refunded, 0 = no money moved. */
  signedMinor: number;
  amountMinor: number;
}

export interface DailyStatement {
  date: string;
  capturedMinor: number;
  capturedCount: number;
  refundedMinor: number;
  refundedCount: number;
  netMinor: number;
  lines: StatementLine[];
}

export interface RefundRequest {
  refundId: string;
  transactionId: string;
  amountMinor: number;
  currency: 'MAD';
}
