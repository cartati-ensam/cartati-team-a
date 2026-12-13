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
}

export interface CartItem {
  product: Product;
  quantity: number;
}

export interface CreatePaymentRequest {
  idempotencyKey: string;
  merchantId: string;
  amountMinor: number;
  currency: 'MAD';
  channel: 'ECOMMERCE';
  pan: string;
  expiry: string;
  cvv: string;
  otp?: string;
  transactionId?: string;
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

export function formatAmountMad(amountMinor: number): string {
  return `${(amountMinor / 100).toFixed(2)} MAD`;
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
