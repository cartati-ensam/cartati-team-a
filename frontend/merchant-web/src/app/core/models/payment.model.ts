export type TransactionStatus =
  | 'EN_ATTENTE'
  | 'OTP_REQUIRED'
  | 'AUTORISEE'
  | 'REFUSEE'
  | 'ANNULEE'
  | 'CAPTUREE'
  | 'REMBOURSEE';

export type RefusalCode =
  | 'SOLDE_INSUFFISANT'
  | 'CARTE_BLOQUEE'
  | 'CARTE_EXPIREE'
  | 'PLAFOND_DEPASSE'
  | 'OTP_INVALIDE'
  | 'SUSPICION_FRAUDE'
  | 'BANQUE_INDISPONIBLE'
  | 'CVV_INVALIDE'
  | 'CARTE_INCONNUE';

export interface Product {
  id: string;
  name: string;
  description: string;
  category: string;
  /** Integer cents (minor units), e.g. 12500 = 125.00 MAD. Never float in API payloads. */
  priceMinor: number;
  /** SVG path drawn in the product image slot (demo shop has no real pictures). */
  icon?: string;
}

export interface CartItem {
  product: Product;
  quantity: number;
}

export type PaymentChannel = 'ECOMMERCE' | 'TERMINAL' | 'WALLET_QR';

export interface CreatePaymentRequest {
  idempotencyKey: string;
  merchantId: string;
  amountMinor: number;
  currency: 'MAD';
  channel: PaymentChannel;
  pan: string;
  expiry: string;
  cvv: string;
  otp?: string;
  transactionId?: string;
  terminalId?: string;
}

/**
 * QR / mobile wallet payment: the terminal reads a token + one-time cryptogram, never a PAN.
 * MISSING-ENDPOINT PAY-02: acquirer-service does not accept this payload yet.
 */
export interface WalletPaymentRequest {
  idempotencyKey: string;
  transactionId: string;
  merchantId: string;
  terminalId?: string;
  amountMinor: number;
  currency: 'MAD';
  channel: 'WALLET_QR';
  /** Raw content of the QR code, e.g. CTI1.tok_7Q2F.cry_93ab41 */
  qrPayload: string;
}

export interface PaymentResponse {
  transactionId: string;
  status: TransactionStatus;
  refusalCode?: RefusalCode;
  authorizationCode?: string;
  maskedPan?: string;
  amountMinor: number;
  currency: string;
  respondedAt: string;
}

/** 123456 -> "1 234,56" (French format, integer cents in, never a float in the API). */
export function formatAmount(amountMinor: number): string {
  const negative = amountMinor < 0;
  const abs = Math.abs(Math.trunc(amountMinor));
  const units = Math.floor(abs / 100).toString().replace(/\B(?=(\d{3})+(?!\d))/g, ' ');
  const cents = (abs % 100).toString().padStart(2, '0');
  return `${negative ? '− ' : ''}${units},${cents}`;
}

/** 123456 -> "1 234,56 MAD" */
export function formatAmountMad(amountMinor: number): string {
  return `${formatAmount(amountMinor)} MAD`;
}

/** "1 234,56" or "1234.5" typed by a user -> integer cents, or null if invalid. */
export function parseAmountToMinor(text: string): number | null {
  const clean = text.replace(/\s/g, '').replace(',', '.');
  if (!/^\d+(\.\d{0,2})?$/.test(clean)) {
    return null;
  }
  const [units, decimals = ''] = clean.split('.');
  return Number(units) * 100 + Number(decimals.padEnd(2, '0'));
}

export function refusalMessage(code?: RefusalCode): string {
  switch (code) {
    case 'SOLDE_INSUFFISANT':
      return 'Solde insuffisant sur le compte associé à cette carte.';
    case 'CARTE_BLOQUEE':
      return 'Carte bloquée ou mise en opposition.';
    case 'CARTE_EXPIREE':
      return 'Carte expirée ou date d’expiration incorrecte.';
    case 'PLAFOND_DEPASSE':
      return 'Plafond journalier ou mensuel dépassé.';
    case 'OTP_INVALIDE':
      return 'Code OTP invalide ou expiré.';
    case 'SUSPICION_FRAUDE':
      return 'Opération refusée par le contrôle anti-fraude.';
    case 'BANQUE_INDISPONIBLE':
      return 'Banque émettrice momentanément indisponible.';
    case 'CVV_INVALIDE':
      return 'Cryptogramme visuel (CVV) incorrect.';
    case 'CARTE_INCONNUE':
      return 'Carte inconnue ou non reconnue.';
    default:
      return 'Paiement refusé par la banque émettrice.';
  }
}
