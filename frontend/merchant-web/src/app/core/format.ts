import { Pipe, PipeTransform } from '@angular/core';
import { formatAmount, formatAmountMad } from './models/payment.model';

/** {{ 123456 | mad }} -> "1 234,56 MAD"; {{ 123456 | mad:false }} -> "1 234,56" */
@Pipe({ name: 'mad', standalone: true })
export class MadPipe implements PipeTransform {
  transform(amountMinor: number | null | undefined, withCurrency = true): string {
    if (amountMinor === null || amountMinor === undefined) {
      return '—';
    }
    return withCurrency ? formatAmountMad(amountMinor) : formatAmount(amountMinor);
  }
}

const pad = (n: number) => n.toString().padStart(2, '0');

/** ISO date -> "17/12/2026 14:32" (or "17/12 14:32" with 'short', "14:32" with 'time'). */
export function formatDate(iso: string, mode: 'full' | 'short' | 'time' | 'day' = 'full'): string {
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) {
    return iso;
  }
  const day = `${pad(d.getDate())}/${pad(d.getMonth() + 1)}`;
  const time = `${pad(d.getHours())}:${pad(d.getMinutes())}`;
  switch (mode) {
    case 'short':
      return `${day} ${time}`;
    case 'time':
      return time;
    case 'day':
      return `${day}/${d.getFullYear()}`;
    default:
      return `${day}/${d.getFullYear()} ${time}`;
  }
}

@Pipe({ name: 'frDate', standalone: true })
export class FrDatePipe implements PipeTransform {
  transform(iso: string | null | undefined, mode: 'full' | 'short' | 'time' | 'day' = 'full'): string {
    return iso ? formatDate(iso, mode) : '—';
  }
}

/** "4970101201561234" -> "497010******1234" (the only card-number form allowed outside the issuer). */
export function maskPan(pan: string): string {
  const digits = pan.replace(/\D/g, '');
  if (digits.length < 10) {
    return digits;
  }
  return `${digits.slice(0, 6)}${'*'.repeat(Math.max(6, digits.length - 10))}${digits.slice(-4)}`;
}

/** Short human reference shown in the UI: first 8 hex chars of the UUID, e.g. TX-7B6F9A0E. */
export function txReference(transactionId: string, prefix = 'TX'): string {
  return `${prefix}-${transactionId.replace(/-/g, '').slice(0, 8).toUpperCase()}`;
}

export function uuid(): string {
  return crypto.randomUUID();
}
