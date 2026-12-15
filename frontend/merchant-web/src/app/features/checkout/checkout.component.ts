import { Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { environment } from '../../../environments/environment';
import {
  CreatePaymentRequest,
  PaymentResponse,
  formatAmountMad,
  refusalMessage
} from '../../core/models/payment.model';
import { AcquirerPaymentService } from '../../core/services/acquirer-payment.service';
import { CartService } from '../../core/services/cart.service';

@Component({
  selector: 'app-checkout',
  standalone: true,
  imports: [ReactiveFormsModule, RouterLink],
  template: `
    <div class="checkout-layout">
      <div class="checkout-card">
        <div class="header-row">
          <h1>Paiement sécurisé par carte</h1>
          <a routerLink="/shop" class="back-link">← Retour à la boutique</a>
        </div>

        @if (cart.totalMinor() === 0 && !paymentResult()) {
          <div class="alert alert-info">
            Votre panier est vide.
            <a routerLink="/shop">Retourner à la boutique</a> pour ajouter des articles.
          </div>
        } @else {
          <div class="order-summary">
            <span>Montant total ({{ cart.itemCount() }} article(s))</span>
            <strong>{{ formatMad(paymentResult()?.amountMinor ?? cart.totalMinor()) }}</strong>
          </div>

          @if (paymentResult(); as result) {
            @if (result.status === 'AUTORISEE') {
              <div class="alert alert-success">
                <h2>Paiement accepté</h2>
                <p>Code d'autorisation : <strong>{{ result.authorizationCode || '—' }}</strong></p>
                <p>Référence transaction : <code>{{ result.transactionId }}</code></p>
                @if (result.maskedPan) {
                  <p>Carte : {{ result.maskedPan }}</p>
                }
                <a routerLink="/shop" class="btn-secondary" (click)="resetOrder()">Nouvelle commande</a>
              </div>
            } @else if (result.status === 'REFUSEE') {
              <div class="alert alert-error">
                <h2>Paiement refusé</h2>
                <p>{{ getRefusalMessage(result.refusalCode) }}</p>
                <p class="code-line">Code : <code>{{ result.refusalCode || 'REFUSEE' }}</code></p>
                <p class="code-line">Transaction : <code>{{ result.transactionId }}</code></p>
                <button type="button" class="btn-secondary" (click)="retryWithNewKey()">
                  Réessayer avec une autre carte
                </button>
              </div>
            } @else if (result.status === 'EN_ATTENTE') {
              <div class="alert alert-warning">
                <h2>Paiement en attente de confirmation</h2>
                <p>
                  Aucune réponse définitive reçue dans le délai imparti. Le paiement n'est jamais accepté par défaut.
                </p>
                <p class="code-line">Transaction : <code>{{ result.transactionId }}</code></p>
                <button type="button" class="btn-primary" [disabled]="submitting()" (click)="pollStatus()">
                  {{ submitting() ? 'Vérification...' : 'Vérifier le statut' }}
                </button>
              </div>
            } @else if (result.status === 'OTP_REQUIRED') {
              <div class="alert alert-info">
                <h2>Validation 3-D Secure (OTP) requise</h2>
                <p>Saisissez le code à 6 chiffres pour confirmer la transaction <code>{{ result.transactionId }}</code>.</p>
                <form [formGroup]="otpForm" (ngSubmit)="submitOtp()" class="otp-form">
                  <input
                    type="text"
                    inputmode="numeric"
                    maxlength="6"
                    formControlName="otp"
                    placeholder="123456"
                    aria-label="Code OTP" />
                  <button type="submit" class="btn-primary" [disabled]="otpForm.invalid || submitting()">
                    {{ submitting() ? 'Validation...' : 'Confirmer OTP' }}
                  </button>
                </form>
              </div>
            }
          }

          @if (!paymentResult()) {
            <form [formGroup]="cardForm" (ngSubmit)="submitPayment()" class="card-form">
              <label>
                <span>Numéro de carte (PAN)</span>
                <input
                  type="text"
                  inputmode="numeric"
                  maxlength="19"
                  formControlName="pan"
                  placeholder="4970100000001234"
                  autocomplete="cc-number" />
              </label>

              <div class="row-2">
                <label>
                  <span>Expiration (MM/AA)</span>
                  <input
                    type="text"
                    maxlength="5"
                    formControlName="expiry"
                    placeholder="09/28"
                    autocomplete="cc-exp" />
                </label>

                <label>
                  <span>CVV</span>
                  <input
                    type="password"
                    inputmode="numeric"
                    maxlength="3"
                    formControlName="cvv"
                    placeholder="123"
                    autocomplete="cc-csc" />
                </label>
              </div>

              @if (errorMessage()) {
                <div class="alert alert-error">{{ errorMessage() }}</div>
              }

              <button type="submit" class="btn-primary btn-submit" [disabled]="cardForm.invalid || submitting()">
                {{ submitting() ? 'Traitement en cours...' : 'Payer ' + formatMad(cart.totalMinor()) }}
              </button>
            </form>
          }
        }
      </div>
    </div>
  `,
  styles: [`
    .checkout-layout { max-width: 560px; margin: 0 auto; }
    .checkout-card {
      background: #fff;
      border: 1px solid #e2e8f0;
      border-radius: 12px;
      padding: 1.5rem;
      box-shadow: 0 1px 3px rgba(15, 23, 42, 0.06);
    }
    .header-row {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 1rem;
      margin-bottom: 1.25rem;
    }
    h1 { margin: 0; font-size: 1.35rem; color: #0f172a; }
    .back-link { color: #0284c7; text-decoration: none; font-size: 0.9rem; font-weight: 500; }
    .order-summary {
      display: flex;
      justify-content: space-between;
      align-items: center;
      background: #f8fafc;
      border: 1px solid #e2e8f0;
      border-radius: 8px;
      padding: 0.9rem 1rem;
      margin-bottom: 1.25rem;
    }
    .card-form { display: flex; flex-direction: column; gap: 1rem; }
    label { display: flex; flex-direction: column; gap: 0.35rem; font-size: 0.875rem; font-weight: 600; color: #334155; }
    input {
      padding: 0.65rem 0.75rem;
      border: 1px solid #cbd5e1;
      border-radius: 8px;
      font-size: 1rem;
      box-sizing: border-box;
      width: 100%;
    }
    .row-2 { display: grid; grid-template-columns: 1fr 1fr; gap: 1rem; }
    .btn-primary, .btn-secondary {
      border: none;
      border-radius: 8px;
      padding: 0.75rem 1rem;
      font-weight: 600;
      cursor: pointer;
      text-decoration: none;
      display: inline-block;
      text-align: center;
    }
    .btn-primary { background: #0284c7; color: #fff; }
    .btn-primary:disabled { opacity: 0.6; cursor: not-allowed; }
    .btn-secondary { background: #e2e8f0; color: #0f172a; margin-top: 0.5rem; }
    .btn-submit { width: 100%; font-size: 1rem; }
    .alert { padding: 1rem; border-radius: 8px; margin-bottom: 1rem; }
    .alert h2 { margin: 0 0 0.5rem; font-size: 1.1rem; }
    .alert p { margin: 0.25rem 0; }
    .alert-success { background: #dcfce7; color: #166534; border: 1px solid #86efac; }
    .alert-error { background: #fee2e2; color: #991b1b; border: 1px solid #fca5a5; }
    .alert-warning { background: #fef3c7; color: #92400e; border: 1px solid #fcd34d; }
    .alert-info { background: #e0f2fe; color: #075985; border: 1px solid #7dd3fc; }
    .otp-form { display: flex; gap: 0.75rem; margin-top: 0.75rem; }
    .code-line { font-size: 0.85rem; }
  `]
})
export class CheckoutComponent {
  private readonly fb = inject(FormBuilder);
  private readonly acquirerService = inject(AcquirerPaymentService);
  protected readonly cart = inject(CartService);

  protected readonly formatMad = formatAmountMad;
  protected readonly getRefusalMessage = refusalMessage;

  protected readonly submitting = signal(false);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly paymentResult = signal<PaymentResponse | null>(null);

  private idempotencyKey = crypto.randomUUID();

  protected readonly cardForm = this.fb.nonNullable.group({
    pan: ['', [Validators.required, Validators.pattern(/^[0-9]{13,19}$/)]],
    expiry: ['', [Validators.required, Validators.pattern(/^(0[1-9]|1[0-2])\/[0-9]{2}$/)]],
    cvv: ['', [Validators.required, Validators.pattern(/^[0-9]{3}$/)]]
  });

  protected readonly otpForm = this.fb.nonNullable.group({
    otp: ['', [Validators.required, Validators.pattern(/^[0-9]{6}$/)]]
  });

  submitPayment(): void {
    if (this.cardForm.invalid || this.cart.totalMinor() <= 0) {
      return;
    }

    this.submitting.set(true);
    this.errorMessage.set(null);

    const payload: CreatePaymentRequest = {
      idempotencyKey: this.idempotencyKey,
      merchantId: environment.defaultMerchantId,
      amountMinor: this.cart.totalMinor(),
      currency: 'MAD',
      channel: 'ECOMMERCE',
      pan: this.cardForm.controls.pan.value,
      expiry: this.cardForm.controls.expiry.value,
      cvv: this.cardForm.controls.cvv.value
    };

    this.acquirerService.pay(payload).subscribe({
      next: (res) => {
        this.paymentResult.set(res);
        this.submitting.set(false);
        if (res.status === 'AUTORISEE') {
          this.cart.clear();
        }
      },
      error: (err) => {
        this.submitting.set(false);
        if (err?.status === 0 || err?.status === 504) {
          // Rule P1: no answer / timeout -> never accepted by default, stays EN_ATTENTE.
          this.paymentResult.set({
            transactionId: '—',
            status: 'EN_ATTENTE',
            amountMinor: this.cart.totalMinor(),
            currency: 'MAD',
            respondedAt: new Date().toISOString()
          });
          return;
        }
        this.errorMessage.set(
          err?.error?.detail ?? 'Impossible de joindre acquirer-service via la gateway (port 8080).'
        );
      }
    });
  }

  submitOtp(): void {
    const current = this.paymentResult();
    if (this.otpForm.invalid || !current) {
      return;
    }

    this.submitting.set(true);
    this.errorMessage.set(null);

    const payload: CreatePaymentRequest = {
      idempotencyKey: this.idempotencyKey,
      transactionId: current.transactionId,
      merchantId: environment.defaultMerchantId,
      amountMinor: current.amountMinor,
      currency: 'MAD',
      channel: 'ECOMMERCE',
      pan: this.cardForm.controls.pan.value,
      expiry: this.cardForm.controls.expiry.value,
      cvv: this.cardForm.controls.cvv.value,
      otp: this.otpForm.controls.otp.value
    };

    this.acquirerService.pay(payload).subscribe({
      next: (res) => {
        this.paymentResult.set(res);
        this.submitting.set(false);
        if (res.status === 'AUTORISEE') {
          this.cart.clear();
        }
      },
      error: (err) => {
        this.submitting.set(false);
        this.errorMessage.set(err?.error?.detail ?? 'Erreur lors de la vérification OTP.');
      }
    });
  }

  pollStatus(): void {
    const current = this.paymentResult();
    if (!current) {
      return;
    }
    this.submitting.set(true);
    this.acquirerService.getStatus(current.transactionId).subscribe({
      next: (res) => {
        this.paymentResult.set(res);
        this.submitting.set(false);
        if (res.status === 'AUTORISEE') {
          this.cart.clear();
        }
      },
      error: () => {
        this.submitting.set(false);
      }
    });
  }

  retryWithNewKey(): void {
    this.idempotencyKey = crypto.randomUUID();
    this.paymentResult.set(null);
    this.errorMessage.set(null);
  }

  resetOrder(): void {
    this.idempotencyKey = crypto.randomUUID();
    this.paymentResult.set(null);
    this.cardForm.reset();
    this.otpForm.reset();
  }
}
