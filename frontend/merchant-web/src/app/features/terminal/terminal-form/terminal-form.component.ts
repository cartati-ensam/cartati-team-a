import { Component, OnDestroy, OnInit, computed, inject, input, signal } from '@angular/core';
import { Router } from '@angular/router';
import { environment } from '../../../../environments/environment';
import { MadPipe } from '../../../core/format';
import { TerminalCardState } from '../terminal-shell/terminal-shell.component';
import { PaymentFlowService } from '../payment-flow.service';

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

export function expired(expiry: string, now = new Date()): boolean {
  const m = /^(\d{2})\/(\d{2})$/.exec(expiry);
  if (!m) {
    return false;
  }
  const month = Number(m[1]);
  const year = 2000 + Number(m[2]);
  if (month < 1 || month > 12) {
    return true;
  }
  return year < now.getFullYear() || (year === now.getFullYear() && month < now.getMonth() + 1);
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

  protected readonly panSpaced = computed(() => this.card.pan().replace(/(.{4})(?=.)/g, '$1 '));
  protected readonly panErr = computed(() => this.card.pan().length === 16 && !luhnValid(this.card.pan()));
  protected readonly expErr = computed(() => this.card.expiry().length === 5 && expired(this.card.expiry()));
  protected readonly cardOk = computed(() =>
    luhnValid(this.card.pan()) && this.card.expiry().length === 5 && !this.expErr() && this.cvv().length === 3 && this.card.name().trim().length > 1);
  protected readonly qrParsed = computed(() => parseWalletQr(this.qr()));
  protected readonly qrErr = computed(() => this.qr().trim().length > 0 && this.qrParsed() === null);
  protected readonly canPay = computed(() => !this.flow.sending() && (this.tab() === 'qr' ? this.qrParsed() !== null : this.cardOk()));

  ngOnInit(): void {
    this.tab.set(this.mode());
    this.flow.setMethod(this.mode());
    this.flow.ensureStarted();
    if (this.flow.step() !== 'form') {
      this.flow.step.set('form');
    }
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
    let v = (e.target as HTMLInputElement).value.replace(/\D/g, '').slice(0, 4);
    if (v.length > 2) {
      v = `${v.slice(0, 2)}/${v.slice(2)}`;
    }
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
    this.flow.payByCard({ name: this.card.name(), pan: this.card.pan(), expiry: this.card.expiry(), cvv: this.cvv() });
    this.card.clear();
    this.cvv.set('');
  }
}
