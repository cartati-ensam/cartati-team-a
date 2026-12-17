import { TransactionStatus } from './payment.model';

/** French label and design-system badge class for each shared transaction status (contracts/common). */
export const STATUS_META: Record<TransactionStatus, { label: string; badge: string; color: string }> = {
  EN_ATTENTE: { label: 'En attente', badge: 'b-att', color: '#D97706' },
  OTP_REQUIRED: { label: 'Code requis', badge: 'b-otp', color: '#1D4ED8' },
  AUTORISEE: { label: 'Autorisée', badge: 'b-aut', color: '#15803D' },
  REFUSEE: { label: 'Refusée', badge: 'b-ref', color: '#B91C1C' },
  ANNULEE: { label: 'Annulée', badge: 'b-ann', color: '#78716C' },
  CAPTUREE: { label: 'Encaissée', badge: 'b-cap', color: '#0F766E' },
  REMBOURSEE: { label: 'Remboursée', badge: 'b-rem', color: '#6D28D9' }
};

export const ALL_STATUSES = Object.keys(STATUS_META) as TransactionStatus[];
