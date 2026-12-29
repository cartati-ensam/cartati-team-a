import { Component, OnInit, computed, inject, input, signal } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { RouterLink } from '@angular/router';
import { FrDatePipe, MadPipe, uuid } from '../../../core/format';
import { MerchantTransactionDetail, StatusEvent } from '../../../core/models/merchant.model';
import { formatAmount, parseAmountToMinor } from '../../../core/models/payment.model';
import { STATUS_META } from '../../../core/models/status';
import { MerchantApi } from '../../../data/merchant/merchant.api';
import { errorMessage } from '../../../data/missing-endpoint';
import { PaymentApi } from '../../../data/payment/payment.api';
import { StatusBadgeComponent } from '../../../shared/ui/status-badge/status-badge.component';
import { ToastService } from '../../../shared/ui/toast.service';
import { MerchantContext } from '../merchant-context';

/** Time for transaction.status.changed to reach the merchant module before the page reloads. */
const RELOAD_AFTER_CAPTURE_MS = 1500;

const CHANNEL_LABEL = { ECOMMERCE: 'Boutique en ligne · 3-D Secure', TERMINAL: 'Terminal de paiement', WALLET_QR: 'QR portefeuille' } as const;

/**
 * A-12 · Détail d'une transaction — /marchand/transactions/:id (P2 Mohamed), with
 * A-13 · Rembourser (merchant module, MER-04), A-14 · Annuler (payment module, PAY-01) and
 * A-15 · Encaisser (payment module, capture) as modals.
 * Rules: capture or cancel only while AUTORISEE; only a captured payment goes into the evening clearing
 * file (the cardholder is debited then); refund only after capture, total refunded ≤ captured.
 */
@Component({
  selector: 'app-transaction-detail',
  standalone: true,
  imports: [RouterLink, MadPipe, FrDatePipe, StatusBadgeComponent],
  templateUrl: './transaction-detail.component.html',
  styleUrl: './transaction-detail.component.scss'
})
export class TransactionDetailComponent implements OnInit {
  readonly id = input.required<string>();
  private readonly api = inject(MerchantApi);
  private readonly payments = inject(PaymentApi);
  private readonly ctx = inject(MerchantContext);
  private readonly toast = inject(ToastService);

  protected readonly tx = signal<MerchantTransactionDetail | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal(false);

  protected readonly remaining = computed(() => {
    const t = this.tx();
    return t ? Math.max(0, t.capturedMinor - t.refundedMinor) : 0;
  });
  protected readonly refundable = computed(() => this.tx()?.status === 'CAPTUREE' && this.remaining() > 0);

  // A-13 state
  protected readonly refundOpen = signal(false);
  protected readonly refundStep = signal<'edit' | 'confirm' | 'done'>('edit');
  protected readonly mode = signal<'total' | 'part'>('part');
  protected readonly amt = signal('');
  protected readonly refundError = signal<string | null>(null);
  protected readonly amountMinor = computed(() => parseAmountToMinor(this.amt()) ?? 0);
  protected readonly tooMuch = computed(() => this.amountMinor() > this.remaining());
  protected readonly amountOk = computed(() => this.amountMinor() > 0 && !this.tooMuch());
  protected readonly refundTitle = computed(() => ({ edit: 'Rembourser', confirm: 'Confirmer le remboursement', done: 'Remboursement envoyé' })[this.refundStep()]);
  /** One refundId per modal opening: a double click on "Confirmer" cannot refund twice. */
  private refundId = uuid();

  // A-14 state
  protected readonly cancelOpen = signal(false);
  protected readonly cancelled = signal(false);
  protected readonly cancelError = signal<string | null>(null);

  // A-15 state
  protected readonly captureOpen = signal(false);
  protected readonly captured = signal(false);
  protected readonly captureError = signal<string | null>(null);

  ngOnInit(): void {
    this.load();
  }

  protected color(e: StatusEvent): string {
    return e.status === 'REFUND_PARTIAL' ? '#6D28D9' : STATUS_META[e.status].color;
  }

  protected eventLabel(e: StatusEvent): string {
    return e.status === 'REFUND_PARTIAL' ? 'Remboursement partiel' : STATUS_META[e.status].label;
  }

  protected channel(t: MerchantTransactionDetail): string {
    return t.channel === 'ECOMMERCE' ? CHANNEL_LABEL.ECOMMERCE : `${CHANNEL_LABEL[t.channel]} · ${t.terminalLabel}`;
  }

  protected openRefund(): void {
    this.refundId = uuid();
    this.refundStep.set('edit');
    this.refundError.set(null);
    this.setMode('part');
    this.refundOpen.set(true);
  }

  protected closeRefund(): void {
    if (!this.busy()) {
      this.refundOpen.set(false);
    }
  }

  protected setMode(m: 'total' | 'part'): void {
    this.mode.set(m);
    this.amt.set(m === 'total' ? formatAmount(this.remaining()) : '');
  }

  protected onAmt(e: Event): void {
    const el = e.target as HTMLInputElement;
    el.value = el.value.replace(/[^\d,\s]/g, '');
    this.amt.set(el.value);
  }

  protected confirmRefund(): void {
    const t = this.tx();
    if (!t || this.busy()) {
      return;
    }
    this.busy.set(true);
    this.api.refund(this.ctx.id(), { refundId: this.refundId, transactionId: t.transactionId, amountMinor: this.amountMinor(), currency: 'MAD' }).subscribe({
      next: (updated) => {
        this.busy.set(false);
        this.tx.set(updated);
        this.refundStep.set('done');
        this.toast.show(`Remboursement de ${formatAmount(this.amountMinor())} MAD envoyé`);
      },
      error: (e: HttpErrorResponse) => {
        this.busy.set(false);
        this.refundStep.set('edit');
        this.refundError.set(errorMessage(e, 'Remboursement refusé.'));
      }
    });
  }

  protected openCancel(): void {
    this.cancelled.set(false);
    this.cancelError.set(null);
    this.cancelOpen.set(true);
  }

  protected confirmCancel(): void {
    const t = this.tx();
    if (!t || this.busy()) {
      return;
    }
    this.busy.set(true);
    this.payments.cancel(t.transactionId).subscribe({
      next: () => {
        this.busy.set(false);
        this.cancelled.set(true);
        this.toast.show(`Paiement ${t.reference} annulé`);
        this.load();
      },
      error: (e) => {
        this.busy.set(false);
        this.cancelError.set(errorMessage(e, 'Annulation impossible.'));
      }
    });
  }

  protected openCapture(): void {
    this.captured.set(false);
    this.captureError.set(null);
    this.captureOpen.set(true);
  }

  protected closeCapture(): void {
    if (!this.busy()) {
      this.captureOpen.set(false);
    }
  }

  protected confirmCapture(): void {
    const t = this.tx();
    if (!t || this.busy()) {
      return;
    }
    this.busy.set(true);
    this.payments.capture(t.transactionId).subscribe({
      next: () => {
        this.busy.set(false);
        this.captured.set(true);
        // The merchant view is fed by transaction.status.changed (asynchronous): show the new state
        // right away, then reload once the event has had time to arrive.
        this.tx.set({
          ...t,
          status: 'CAPTUREE',
          capturedMinor: t.amountMinor,
          timeline: [...t.timeline, { status: 'CAPTUREE', at: new Date().toISOString(), detail: 'Encaissée · incluse dans la compensation du soir' }]
        });
        this.toast.show(`Paiement ${t.reference} encaissé`);
        setTimeout(() => this.load(), RELOAD_AFTER_CAPTURE_MS);
      },
      error: (e) => {
        this.busy.set(false);
        this.captureError.set(errorMessage(e, 'Encaissement impossible.'));
      }
    });
  }

  private load(): void {
    this.api.transaction(this.ctx.id(), this.id()).subscribe({
      // Keep the captured state shown if the event has not reached the merchant module yet.
      next: (t) => this.tx.set(this.captured() && t.status === 'AUTORISEE' ? { ...t, status: 'CAPTUREE', capturedMinor: t.amountMinor } : t),
      error: (e: HttpErrorResponse) => this.error.set(e.status === 404 ? 'Transaction introuvable.' : errorMessage(e, 'Transaction indisponible.'))
    });
  }
}
