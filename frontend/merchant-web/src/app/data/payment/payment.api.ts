import { Injectable, inject, signal } from '@angular/core';
import { Observable } from 'rxjs';
import { maskPan } from '../../core/format';
import { CreatePaymentRequest, PaymentResponse, RefusalCode, WalletPaymentRequest } from '../../core/models/payment.model';
import { AcquirerPaymentService } from '../../core/services/acquirer-payment.service';
import { missingEndpoint } from '../missing-endpoint';
import { mockDelay, mockError } from '../mock-delay';
import { MockStore } from '../mock-store';

/** acquirer-service, module payment (P1 Hanane). */
export abstract class PaymentApi {
  /** POST /api/acquirer/payments. Also used for the OTP resubmit: same transactionId + otp. */
  abstract pay(request: CreatePaymentRequest): Observable<PaymentResponse>;
  /** QR / wallet payment: token + cryptogram instead of a PAN. */
  abstract payWallet(request: WalletPaymentRequest): Observable<PaymentResponse>;
  /** GET /api/acquirer/payments/{transactionId}: polled every 3 s while EN_ATTENTE. */
  abstract status(transactionId: string): Observable<PaymentResponse>;
  /** POST /api/acquirer/payments/{transactionId}/capture: AUTORISEE -> CAPTUREE (merchant cashes the payment). */
  abstract capture(transactionId: string): Observable<PaymentResponse>;
  /** Cancel before capture (only while AUTORISEE). */
  abstract cancel(transactionId: string): Observable<PaymentResponse>;
}

@Injectable()
export class HttpPaymentApi extends PaymentApi {
  /** P1 Hanane's service (CFL-65/66), kept as the single place that knows the payment URLs. */
  private readonly acquirer = inject(AcquirerPaymentService);

  pay(request: CreatePaymentRequest): Observable<PaymentResponse> {
    return this.acquirer.pay(request);
  }

  payWallet(_request: WalletPaymentRequest): Observable<PaymentResponse> {
    // TODO(MISSING-ENDPOINT: PAY-02) acquirer-service only accepts a PAN today; it must accept the QR token + cryptogram.
    return missingEndpoint('PAY-02', 'POST /api/acquirer/payments (channel WALLET_QR, qrPayload)');
  }

  status(transactionId: string): Observable<PaymentResponse> {
    return this.acquirer.getStatus(transactionId);
  }

  capture(transactionId: string): Observable<PaymentResponse> {
    return this.acquirer.capture(transactionId);
  }

  cancel(transactionId: string): Observable<PaymentResponse> {
    return this.acquirer.cancel(transactionId);
  }
}

/** What the mock bank answers. Chosen in the "Démo" bar of the terminal (mock mode only). */
export type DemoScenario = 'otp' | 'ok' | 'ko' | 'wait';

@Injectable({ providedIn: 'root' })
export class DemoBank {
  readonly scenario = signal<DemoScenario>('otp');
  readonly refusal = signal<RefusalCode>('SOLDE_INSUFFISANT');
  /** The code the mock "cardholder app" shows. */
  readonly otpCode = '123456';
}

interface MockTx { response: PaymentResponse; otpAttempts: number; polls: number }

@Injectable()
export class MockPaymentApi extends PaymentApi {
  private readonly demo = inject(DemoBank);
  private readonly store = inject(MockStore);
  private readonly txs = new Map<string, MockTx>();

  pay(request: CreatePaymentRequest): Observable<PaymentResponse> {
    const transactionId = request.transactionId ?? crypto.randomUUID();
    const existing = this.txs.get(transactionId);

    // OTP resubmit with the same transactionId.
    if (existing && request.otp) {
      if (request.otp === this.demo.otpCode) {
        return this.answer(existing, { status: 'AUTORISEE', authorizationCode: authCode(transactionId) }, request.channel);
      }
      // Contract (switch-issuer.yaml): max 3 attempts; a wrong code answers OTP_REQUIRED again,
      // the third wrong code answers REFUSEE + OTP_INVALIDE.
      existing.otpAttempts--;
      if (existing.otpAttempts <= 0) {
        return this.answer(existing, { status: 'REFUSEE', refusalCode: 'OTP_INVALIDE' }, request.channel);
      }
      return this.answer(existing, { status: 'OTP_REQUIRED' }, request.channel, 900);
    }
    // Same request twice (idempotency): same answer, no second debit.
    if (existing) {
      return mockDelay(existing.response, 400);
    }

    const tx: MockTx = {
      response: {
        transactionId,
        status: 'EN_ATTENTE',
        amountMinor: request.amountMinor,
        currency: request.currency,
        maskedPan: maskPan(request.pan),
        respondedAt: new Date().toISOString()
      },
      otpAttempts: 3,
      polls: 0
    };
    this.txs.set(transactionId, tx);
    // The wallet cryptogram is already strong authentication: a QR payment never asks for an OTP.
    const scenario = request.channel === 'WALLET_QR' && this.demo.scenario() === 'otp' ? 'ok' : this.demo.scenario();
    if (scenario === 'ok') {
      return this.answer(tx, { status: 'AUTORISEE', authorizationCode: authCode(transactionId) }, request.channel, 1800);
    }
    if (scenario === 'ko') {
      return this.answer(tx, { status: 'REFUSEE', refusalCode: this.demo.refusal() }, request.channel, 1800);
    }
    if (scenario === 'wait') {
      return this.answer(tx, { status: 'EN_ATTENTE' }, request.channel, 3600);
    }
    return this.answer(tx, { status: 'OTP_REQUIRED' }, request.channel, 1800);
  }

  payWallet(request: WalletPaymentRequest): Observable<PaymentResponse> {
    if (!/^CTI1\.tok_\w+\.cry_\w+$/.test(request.qrPayload.trim())) {
      return mockError(400, 'VALIDATION_ERROR', 'QR code illisible ou expiré. Demandez au client de le régénérer.', 700);
    }
    return this.pay({
      idempotencyKey: request.idempotencyKey,
      transactionId: request.transactionId,
      merchantId: request.merchantId,
      amountMinor: request.amountMinor,
      currency: 'MAD',
      channel: 'WALLET_QR',
      pan: '4970102233445566',
      expiry: '12/29',
      cvv: ''
    });
  }

  status(transactionId: string): Observable<PaymentResponse> {
    const tx = this.txs.get(transactionId);
    if (!tx) {
      return mockError(404, 'NOT_FOUND', 'Transaction inconnue.');
    }
    tx.polls++;
    if (tx.response.status === 'EN_ATTENTE' && tx.polls >= 2) {
      return this.answer(tx, { status: 'AUTORISEE', authorizationCode: authCode(transactionId) }, 'TERMINAL', 500);
    }
    return mockDelay(tx.response, 500);
  }

  capture(transactionId: string): Observable<PaymentResponse> {
    const known = this.store.find(transactionId);
    if (!known) {
      return mockError(404, 'NOT_FOUND', 'Transaction inconnue.');
    }
    if (known.status !== 'AUTORISEE') {
      return mockError(409, 'INVALID_STATUS_TRANSITION', 'Seul un paiement autorisé peut être encaissé.');
    }
    this.store.upsertFromPayment({ transactionId: known.transactionId, status: 'CAPTUREE', amountMinor: known.amountMinor, channel: known.channel });
    return mockDelay<PaymentResponse>({ transactionId: known.transactionId, status: 'CAPTUREE', amountMinor: known.amountMinor, currency: 'MAD', maskedPan: known.maskedPan, respondedAt: new Date().toISOString() }, 700);
  }

  cancel(transactionId: string): Observable<PaymentResponse> {
    const known = this.store.find(transactionId);
    if (known && known.status !== 'AUTORISEE') {
      return mockError(409, 'INVALID_STATUS_TRANSITION', 'Seul un paiement autorisé et non encaissé peut être annulé.');
    }
    if (known) {
      this.store.upsertFromPayment({ transactionId: known.transactionId, status: 'ANNULEE', amountMinor: known.amountMinor, channel: known.channel });
      return mockDelay<PaymentResponse>({ transactionId: known.transactionId, status: 'ANNULEE', amountMinor: known.amountMinor, currency: 'MAD', maskedPan: known.maskedPan, respondedAt: new Date().toISOString() }, 700);
    }
    return mockError(404, 'NOT_FOUND', 'Transaction inconnue.');
  }

  private answer(tx: MockTx, patch: Partial<PaymentResponse>, channel: CreatePaymentRequest['channel'], ms = 1300): Observable<PaymentResponse> {
    tx.response = { ...tx.response, ...patch, respondedAt: new Date().toISOString() };
    this.store.upsertFromPayment({
      transactionId: tx.response.transactionId,
      status: tx.response.status,
      amountMinor: tx.response.amountMinor,
      maskedPan: tx.response.maskedPan,
      refusalCode: tx.response.refusalCode,
      authorizationCode: tx.response.authorizationCode,
      channel
    });
    return mockDelay(tx.response, ms);
  }
}

function authCode(transactionId: string): string {
  return transactionId.replace(/-/g, '').slice(0, 6).toUpperCase();
}
