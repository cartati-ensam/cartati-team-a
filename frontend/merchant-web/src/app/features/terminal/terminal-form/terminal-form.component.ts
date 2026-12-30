import { Component, OnDestroy, OnInit, computed, inject, input, signal } from '@angular/core';
import { Router } from '@angular/router';
import { environment } from '../../../../environments/environment';
import { MadPipe } from '../../../core/format';
import { formatAmount, parseAmountToMinor } from '../../../core/models/payment.model';
import { TerminalCardState } from '../terminal-shell/terminal-shell.component';
import { MAX_TERMINAL_AMOUNT_MINOR, PaymentFlowService } from '../payment-flow.service';

const TEST_CARD = { name: 'Salma Alaoui', pan: '4970101201561234', expiry: '12/29', cvv: '123' };

/** Code affiché par la banque de démonstration (PAY-02). */
export const DEMO_WALLET_QR = 'CTI1.tok_7Q2F.cry_93ab41';

export interface WalletQr {
  token: string;
  cryptogram: string;
}

/** Lit le QR du portefeuille : `CTI1.<token>.<cryptogram>`, jamais un PAN. */
export function parseWalletQr(raw: string): WalletQr | null {
  const match = /^CTI1\.tok_(\w+)\.cry_(\w+)$/.exec(raw.trim());
  return match ? { token: match[1], cryptogram: match[2] } : null;
}

export function luhnValid(pan: string): boolean {
  if (!/^\d{13,19}$/.test(pan)) {
    return false;
  }
  let sum = 0;
  [...pan].reverse().forEach((ch, i) => {
    let d = Number(ch);
    if (i % 2) {
      d *= 2;
      if (d > 9) {
        d -= 9;
      }
    }
    sum += d;
  });
  return sum % 10 === 0;
}

const MM_YY = /^(\d{2})\/(\d{2})$/;
const VALIDITY = /^(\d{2})\/(\d{2}) (\d{2}):(\d{2})$/;

export type ExpiryCheck =
  | { state: 'incomplete' }
  | { state: 'invalid' }
  | { state: 'expired'; cardExpiry: string }
  | { state: 'valid'; cardExpiry: string };

/** Raw digits typed/pasted into the expiry field -> MM/AA, or dd/MM HH:mm for a Team C virtual card. */
export function formatExpiry(raw: string): string {
  const digits = raw.replace(/\D/g, '').slice(0, 8);
  if (digits.length > 4) {
    const dd = digits.slice(0, 2);
    const mm = digits.slice(2, 4);
    const hh = digits.slice(4, 6);
    const min = digits.slice(6, 8);
    return `${dd}/${mm}${hh ? ` ${hh}${min ? `:${min}` : ''}` : ''}`;
  }
  return digits.length > 2 ? `${digits.slice(0, 2)}/${digits.slice(2)}` : digits;
}

function validityDate(day: number, month: number, hour: number, minute: number, now: Date): { date: Date; year: number } | null {
  if (month < 1 || month > 12 || day < 1 || hour > 23 || minute > 59) {
    return null;
  }
  let best: { date: Date; year: number; dist: number } | null = null;
  for (const year of [now.getFullYear() - 1, now.getFullYear(), now.getFullYear() + 1]) {
    const date = new Date(year, month - 1, day, hour, minute, 0, 0);
    const sameDate = date.getFullYear() === year && date.getMonth() === month - 1 && date.getDate() === day
      && date.getHours() === hour && date.getMinutes() === minute;
    if (!sameDate) {
      continue;
    }
    const dist = Math.abs(date.getTime() - now.getTime());
    if (!best || dist < best.dist) {
      best = { date, year, dist };
    }
  }
  return best ? { date: best.date, year: best.year } : null;
}

/**
 * Team A terminal ↔ Team C virtual card compatibility.
 * Accepts the usual card expiry MM/AA and the virtual-card validity dd/MM HH:mm shown by Team C
 * (`client.api.ts`). A virtual card lives at most 24 h, so its year is the one (current, previous
 * or next) closest to now; the acquirer/switch/card-service always receive MM/AA.
 */
export function checkExpiry(expiry: string, now = new Date()): ExpiryCheck {
  const mmYy = MM_YY.exec(expiry);
  if (mmYy) {
    const month = Number(mmYy[1]);
    const year = 2000 + Number(mmYy[2]);
    if (month < 1 || month > 12) {
      return { state: 'invalid' };
    }
    const isExpired = year < now.getFullYear() || (year === now.getFullYear() && month < now.getMonth() + 1);
    return isExpired ? { state: 'expired', cardExpiry: expiry } : { state: 'valid', cardExpiry: expiry };
  }
  const validity = VALIDITY.exec(expiry);
  if (validity) {
    const day = Number(validity[1]);
    const month = Number(validity[2]);
    const hour = Number(validity[3]);
    const minute = Number(validity[4]);
    const parsed = validityDate(day, month, hour, minute, now);
    if (!parsed) {
      return { state: 'invalid' };
    }
    const cardExpiry = `${String(month).padStart(2, '0')}/${String(parsed.year % 100).padStart(2, '0')}`;
    return parsed.date.getTime() <= now.getTime()
      ? { state: 'expired', cardExpiry }
      : { state: 'valid', cardExpiry };
  }
  return { state: 'incomplete' };
}

export function expired(expiry: string, now = new Date()): boolean {
  return checkExpiry(expiry, now).state === 'expired';
}

/**
 * A-05 · Saisie de la carte — /paiement/carte and A-06 · Paiement par QR — /paiement/qr (P1 Hanane).
 * Client-side checks are for comfort only: the issuer does the real verification.
 */
@Component({
  selector: 'app-terminal-form',
  standalone: true,
  imports: [MadPipe],
  templateUrl: './terminal-form.component.html',
  styleUrl: './terminal-form.component.scss'
})
export class TerminalFormComponent implements OnInit, OnDestroy {
  readonly mode = input<'card' | 'qr'>('card');
  protected readonly flow = inject(PaymentFlowService);
  protected readonly card = inject(TerminalCardState);
  private readonly router = inject(Router);
  protected readonly useMocks = environment.useMocks;
  protected readonly tab = signal<'card' | 'qr'>('card');
  protected readonly cvv = signal('');
  protected readonly qr = signal('');
  protected readonly scanned = signal<WalletQr | null>(null);
  /** Terminal: what the cashier typed in « Montant à encaisser » (the shop shows the cart total instead). */
  protected readonly amountText = signal('');
  protected readonly amountErr = computed(() => {
    const text = this.amountText().trim();
    if (!text) {
      return null;
    }
    const minor = parseAmountToMinor(text);
    if (minor === null) {
      return 'Montant invalide (exemple : 249,90)';
    }
    if (minor <= 0) {
      return 'Le montant doit être supérieur à 0';
    }
    return minor > MAX_TERMINAL_AMOUNT_MINOR ? `Montant maximum : ${formatAmount(MAX_TERMINAL_AMOUNT_MINOR)} MAD` : null;
  });
  protected readonly amountOk = computed(() => this.flow.amountMinor() > 0 && this.flow.amountMinor() <= MAX_TERMINAL_AMOUNT_MINOR);

  protected readonly panSpaced = computed(() => this.card.pan().replace(/(.{4})(?=.)/g, '$1 '));
  protected readonly panErr = computed(() => this.card.pan().length === 16 && !luhnValid(this.card.pan()));
  protected readonly expState = computed(() => checkExpiry(this.card.expiry()));
  protected readonly expErr = computed(() => this.expState().state === 'expired' || this.expState().state === 'invalid');
  protected readonly expHint = computed(() => {
    const state = this.expState().state;
    return state === 'expired' ? 'Carte expirée' : state === 'invalid' ? 'Date invalide (MM/AA ou JJ/MM HH:mm)' : null;
  });
  protected readonly cardOk = computed(() =>
    luhnValid(this.card.pan()) && this.expState().state === 'valid' && this.cvv().length === 3 && this.card.name().trim().length > 1);
  protected readonly qrParsed = computed(() => parseWalletQr(this.qr()));
  protected readonly qrErr = computed(() => this.qr().trim().length > 0 && this.qrParsed() === null);
  protected readonly canPay = computed(() => !this.flow.sending() && this.amountOk() && (this.tab() === 'qr' ? this.qrParsed() !== null : this.cardOk()));

  ngOnInit(): void {
    this.tab.set(this.mode());
    this.flow.setMethod(this.mode());
    this.flow.ensureStarted();
    if (this.flow.step() !== 'form') {
      this.flow.step.set('form');
    }
    // Correcting a refused payment: only the CVV has to be typed again.
    const kept = this.mode() === 'card' ? this.flow.takePrefill() : null;
    if (kept) {
      this.card.name.set(kept.name);
      this.card.pan.set(kept.pan);
      this.card.expiry.set(kept.expiry);
    }
    // Coming back with an amount already set ("Essayer une autre carte", switching Carte/QR): show it.
    if (!this.flow.fromShop() && this.flow.amountMinor() > 0) {
      this.amountText.set(formatAmount(this.flow.amountMinor()));
    }
  }

  protected onAmount(e: Event): void {
    const el = e.target as HTMLInputElement;
    el.value = el.value.replace(/[^\d,.\s]/g, '').slice(0, 14);
    this.amountText.set(el.value);
    const minor = parseAmountToMinor(el.value);
    this.flow.setAmount(minor !== null && minor > 0 && minor <= MAX_TERMINAL_AMOUNT_MINOR ? minor : 0);
  }

  ngOnDestroy(): void {
    // The CVV never outlives the form.
    this.cvv.set('');
    this.card.cvvLength.set(0);
  }

  protected switchTab(tab: 'card' | 'qr'): void {
    void this.router.navigate([tab === 'card' ? '/paiement/carte' : '/paiement/qr']);
  }

  /** Bouton « scanner » du terminal simulé : dépose le code du portefeuille de démo dans le flux. */
  protected simulateScan(): void {
    this.qr.set(DEMO_WALLET_QR);
    this.scanned.set(parseWalletQr(DEMO_WALLET_QR));
    this.flow.error.set(null);
  }

  protected onQr(e: Event): void {
    const value = (e.target as HTMLInputElement).value;
    this.qr.set(value);
    this.scanned.set(parseWalletQr(value));
  }

  protected onName(e: Event): void {
    const v = (e.target as HTMLInputElement).value.replace(/[^A-Za-zÀ-ÿ' -]/g, '').slice(0, 26);
    this.card.name.set(v);
    (e.target as HTMLInputElement).value = v;
  }

  protected onPan(e: Event): void {
    const v = (e.target as HTMLInputElement).value.replace(/\D/g, '').slice(0, 16);
    this.card.pan.set(v);
    (e.target as HTMLInputElement).value = this.panSpaced();
  }

  protected onExp(e: Event): void {
    const v = formatExpiry((e.target as HTMLInputElement).value);
    this.card.expiry.set(v);
    (e.target as HTMLInputElement).value = v;
  }

  protected onCvv(e: Event): void {
    const v = (e.target as HTMLInputElement).value.replace(/\D/g, '').slice(0, 3);
    this.cvv.set(v);
    this.card.cvvLength.set(v.length);
    (e.target as HTMLInputElement).value = v;
  }

  protected fillTest(): void {
    this.card.name.set(TEST_CARD.name);
    this.card.pan.set(TEST_CARD.pan);
    this.card.expiry.set(TEST_CARD.expiry);
    this.cvv.set(TEST_CARD.cvv);
    this.card.cvvLength.set(3);
  }

  protected pay(): void {
    if (!this.canPay()) {
      return;
    }
    if (this.tab() === 'qr') {
      const parsed = this.qrParsed();
      if (parsed) {
        this.flow.payByQr(`CTI1.tok_${parsed.token}.cry_${parsed.cryptogram}`);
      }
      return;
    }
    const expiry = this.expState();
    if (expiry.state !== 'valid') {
      return;
    }
    this.flow.payByCard({ name: this.card.name(), pan: this.card.pan(), expiry: expiry.cardExpiry, cvv: this.cvv() });
    this.card.clear();
    this.cvv.set('');
  }
}
