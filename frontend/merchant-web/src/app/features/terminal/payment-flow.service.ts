import { Injectable, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { Observable, Subscription, combineLatest, interval, of, timer } from 'rxjs';
import { catchError, map, switchMap, takeWhile } from 'rxjs/operators';
import { environment } from '../../../environments/environment';
import { maskPan, uuid } from '../../core/format';
import { CartItem, PaymentChannel, PaymentResponse, RefusalCode } from '../../core/models/payment.model';
import { CartService } from '../../core/services/cart.service';
import { errorMessage } from '../../data/missing-endpoint';
import { PaymentApi } from '../../data/payment/payment.api';

export interface CardInput { name: string; pan: string; expiry: string; cvv: string }
/** What may be shown again after a refusal: never the CVV, the client always types it again. */
export type CardPrefill = Omit<CardInput, 'cvv'>;
export type FlowStep = 'form' | 'proc' | 'otp' | 'result';

/** Refusals that can come from a typing mistake: the client corrects the form instead of starting over. */
const TYPING_MISTAKES: RefusalCode[] = ['CVV_INVALIDE', 'CARTE_INCONNUE', 'CARTE_EXPIREE'];

/** Highest amount the cashier can type on the terminal: 1 000 000,00 MAD. */
export const MAX_TERMINAL_AMOUNT_MINOR = 100_000_000;

/**
 * State of one payment from A-04 (checkout) to A-09 (result).
 * Rules kept from P1 Hanane's checkout (CFL-65):
 *  - the transactionId and the idempotency key are created once; a double click resends the SAME request;
 *  - no answer / timeout (status 0 or 504) => EN_ATTENTE, never accepted by default;
 *  - the OTP is resubmitted with the same transactionId.
 * The card number and CVV stay in memory only for the OTP resubmit. The CVV is wiped at the end; name, number
 * and expiry are kept (memory only) just long enough to correct a typing mistake.
 */
@Injectable({ providedIn: 'root' })
export class PaymentFlowService {
  private readonly api = inject(PaymentApi);
  private readonly cart = inject(CartService);
  private readonly router = inject(Router);

  readonly transactionId = signal(uuid());
  /** Shop: the cart total. Terminal: typed by the cashier for each payment (0 = not typed yet). */
  readonly amountMinor = signal(0);
  readonly lines = signal<CartItem[]>([]);
  readonly channel = signal<PaymentChannel>('TERMINAL');
  readonly method = signal<'card' | 'qr'>('card');
  readonly step = signal<FlowStep>('form');
  readonly phase = signal(0);
  readonly sending = signal(false);
  readonly response = signal<PaymentResponse | null>(null);
  readonly error = signal<string | null>(null);
  readonly otpAttemptsLeft = signal(3);
  readonly otpExpiresAt = signal(0);
  readonly polls = signal(0);
  readonly maskedPan = signal('497010******1234');
  readonly holderName = signal('');

  readonly status = computed(() => this.response()?.status ?? null);
  /** Shop orders pay online (ECOMMERCE); the terminal opened from the merchant space is a TPE. */
  readonly fromShop = computed(() => this.channel() === 'ECOMMERCE');

  /** "Corriger la saisie" is offered: the refusal can be a typing mistake on the card form. */
  readonly canCorrect = computed(() => {
    const res = this.response();
    return this.method() === 'card' && res?.status === 'REFUSEE' && !!res.refusalCode && TYPING_MISTAKES.includes(res.refusalCode);
  });

  private idempotencyKey = uuid();
  private card: CardInput | null = null;
  private refusedCard: CardPrefill | null = null;
  private prefill: CardPrefill | null = null;
  private pollSub?: Subscription;

  /** A-04: creates the transactionId for the cart (Team A owns it end to end). */
  startFromCart(): void {
    this.reset();
    this.lines.set(this.cart.items());
    this.amountMinor.set(this.cart.totalMinor());
    this.channel.set('ECOMMERCE');
  }

  /** Terminal opened from the merchant space: a TPE payment, nothing to prepare (the cashier types the amount). */
  ensureStarted(): void {
    // Kept as the entry point of A-05/A-06; the amount is no longer a fixed demo value.
  }

  /**
   * Terminal only: the amount typed by the cashier. A different amount is a different payment, so it
   * gets a new transactionId and idempotency key (the same transactionId with other data answers 409).
   */
  setAmount(amountMinor: number): void {
    if (this.fromShop() || this.sending() || this.step() !== 'form' || amountMinor === this.amountMinor()) {
      return;
    }
    this.amountMinor.set(amountMinor);
    this.transactionId.set(uuid());
    this.idempotencyKey = uuid();
  }

  setMethod(method: 'card' | 'qr'): void {
    this.method.set(method);
  }

  payByCard(card: CardInput): void {
    if (this.sending()) {
      return;
    }
    this.card = card;
    this.maskedPan.set(maskPan(card.pan));
    this.holderName.set(card.name);
    this.run(this.api.pay({
      idempotencyKey: this.idempotencyKey,
      transactionId: this.transactionId(),
      merchantId: environment.defaultMerchantId,
      terminalId: this.fromShop() ? undefined : environment.defaultTerminalId,
      amountMinor: this.amountMinor(),
      currency: 'MAD',
      channel: this.channel(),
      pan: card.pan,
      expiry: card.expiry,
      cvv: card.cvv
    }));
  }

  payByQr(qrPayload: string): void {
    if (this.sending()) {
      return;
    }
    this.method.set('qr');
    this.maskedPan.set('Portefeuille mobile');
    this.run(this.api.payWallet({
      idempotencyKey: this.idempotencyKey,
      transactionId: this.transactionId(),
      merchantId: environment.defaultMerchantId,
      terminalId: environment.defaultTerminalId,
      amountMinor: this.amountMinor(),
      currency: 'MAD',
      channel: 'WALLET_QR',
      qrPayload
    }));
  }

  /** A-08: resubmit with the SAME transactionId and the code. */
  submitOtp(otp: string): void {
    if (!this.card || this.sending()) {
      return;
    }
    this.sending.set(true);
    this.error.set(null);
    this.api.pay({
      idempotencyKey: this.idempotencyKey,
      transactionId: this.transactionId(),
      merchantId: environment.defaultMerchantId,
      amountMinor: this.amountMinor(),
      currency: 'MAD',
      channel: this.channel(),
      pan: this.card.pan,
      expiry: this.card.expiry,
      cvv: this.card.cvv,
      otp
    }).subscribe({
      next: (res) => {
        this.sending.set(false);
        if (res.status === 'OTP_REQUIRED') {
          // Wrong code, attempts left: stay on A-08 (same transactionId, same expiry).
          this.otpAttemptsLeft.update((n) => Math.max(1, n - 1));
          this.error.set(`Code incorrect · ${this.otpAttemptsLeft()} tentative(s) restante(s)`);
          return;
        }
        this.applyResponse(res);
      },
      error: (err: { status?: number }) => {
        this.sending.set(false);
        this.error.set(errorMessage(err));
      }
    });
  }

  /** "Annuler" on A-08 or after a refusal. Shop: back to the cart, still full. Terminal: back to an empty form. */
  cancel(): void {
    if (this.fromShop()) {
      this.reset();
      void this.router.navigate(['/panier']);
      return;
    }
    this.restart(false);
  }

  /** "Corriger la saisie": a new payment (new transactionId), same amount, the form filled again except the CVV. */
  correct(): void {
    const card = this.refusedCard;
    this.restart();
    this.prefill = card;
  }

  /** Read once by the card form when it opens. */
  takePrefill(): CardPrefill | null {
    const card = this.prefill;
    this.prefill = null;
    return card;
  }

  /** The result screen is left: nothing of the refused card stays in memory. */
  forgetRefusedCard(): void {
    this.refusedCard = null;
  }

  /** "Nouveau paiement" / "Retour à la boutique" after an accepted payment. */
  done(): void {
    if (this.fromShop()) {
      this.reset();
      void this.router.navigate(['/boutique']);
      return;
    }
    this.restart(false);
  }

  /**
   * "Essayer une autre carte": new transactionId, same amount.
   * "Nouveau paiement" on the terminal passes keepAmount = false: the cashier types the next amount.
   */
  restart(keepAmount = true): void {
    const amount = this.amountMinor();
    const channel = this.channel();
    const lines = this.lines();
    this.reset();
    if (keepAmount) {
      this.amountMinor.set(amount);
      this.channel.set(channel);
      this.lines.set(lines);
    }
    void this.router.navigate(['/paiement/carte']);
  }

  /** A-09 "En attente": GET /authorizations status every 3 s until a final answer. */
  startPolling(): void {
    this.pollSub?.unsubscribe();
    this.pollSub = interval(3000).pipe(
      takeWhile(() => this.status() === 'EN_ATTENTE'),
      switchMap(() => this.api.status(this.transactionId()))
    ).subscribe({
      next: (res) => {
        this.polls.update((n) => n + 1);
        if (res.status !== 'EN_ATTENTE') {
          this.response.set(res);
          this.finish(res);
        }
      },
      error: () => this.polls.update((n) => n + 1)
    });
  }

  stopPolling(): void {
    this.pollSub?.unsubscribe();
  }

  private run(call: Observable<PaymentResponse>): void {
    this.sending.set(true);
    this.error.set(null);
    setTimeout(() => {
      // Only if the answer is not already there (a fast failure must not bring the screen back to "processing").
      if (this.sending()) {
        this.step.set('proc');
        this.phase.set(0);
        void this.router.navigate(['/paiement/traitement']);
      }
    }, 450);
    const phases = timer(1650, 1200).pipe(map((i) => Math.min(2, i + 1)));
    const phaseSub = phases.subscribe((p) => this.phase.set(p));
    const outcome = call.pipe(
      map((res) => ({ res, err: null as { status?: number } | null })),
      catchError((err: { status?: number }) => of({ res: null as PaymentResponse | null, err }))
    );
    // The processing animation lasts at least ~3.5 s (answers and failures alike) so the journey is readable during the demo.
    combineLatest([outcome, timer(3500)]).pipe(map(([o]) => o)).subscribe(({ res, err }) => {
      phaseSub.unsubscribe();
      this.sending.set(false);
      if (res) {
        this.applyResponse(res);
        return;
      }
      if (err?.status === 0 || err?.status === 504) {
        // Rule P1: no answer / timeout -> never accepted by default, stays EN_ATTENTE.
        this.applyResponse({ transactionId: this.transactionId(), status: 'EN_ATTENTE', amountMinor: this.amountMinor(), currency: 'MAD', respondedAt: new Date().toISOString() });
        return;
      }
      this.error.set(errorMessage(err));
      // Technical error: back to the form, filled again except the CVV.
      this.prefill = this.withoutCvv();
      this.card = null;
      this.step.set('form');
      void this.router.navigate([this.method() === 'qr' ? '/paiement/qr' : '/paiement/carte']);
    });
  }

  private applyResponse(res: PaymentResponse): void {
    this.response.set(res);
    // A wallet payment carries a token, not a card: keep the "Portefeuille mobile" label.
    if (res.maskedPan && this.method() !== 'qr') {
      this.maskedPan.set(res.maskedPan);
    }
    if (res.status === 'OTP_REQUIRED') {
      this.step.set('otp');
      this.otpExpiresAt.set(Date.now() + 180_000);
      void this.router.navigate(['/paiement/otp']);
      return;
    }
    this.step.set('result');
    void this.router.navigate(['/paiement/resultat']);
    if (res.status === 'EN_ATTENTE') {
      this.startPolling();
    } else {
      this.finish(res);
    }
  }

  private withoutCvv(): CardPrefill | null {
    return this.card && { name: this.card.name, pan: this.card.pan, expiry: this.card.expiry };
  }

  private finish(res: PaymentResponse): void {
    this.refusedCard = this.canCorrect() ? this.withoutCvv() : null;
    this.card = null;
    if (res.status === 'AUTORISEE' && this.fromShop()) {
      this.cart.clear();
    }
  }

  private reset(): void {
    this.pollSub?.unsubscribe();
    this.transactionId.set(uuid());
    this.idempotencyKey = uuid();
    this.card = null;
    this.refusedCard = null;
    this.prefill = null;
    this.step.set('form');
    this.phase.set(0);
    this.sending.set(false);
    this.response.set(null);
    this.error.set(null);
    this.otpAttemptsLeft.set(3);
    this.polls.set(0);
    this.maskedPan.set('497010******1234');
    this.holderName.set('');
    this.channel.set('TERMINAL');
    this.lines.set([]);
    this.amountMinor.set(0);
  }
}
