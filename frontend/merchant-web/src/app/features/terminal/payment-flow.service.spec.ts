import { Component } from '@angular/core';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed, discardPeriodicTasks, fakeAsync, tick } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { CreatePaymentRequest, RefusalCode, refusalMessage } from '../../core/models/payment.model';
import { CartService, DEMO_PRODUCTS } from '../../core/services/cart.service';
import { provideData } from '../../data/data.providers';
import { PaymentFlowService } from './payment-flow.service';
import { TerminalFormComponent } from './terminal-form/terminal-form.component';
import { TerminalCardState } from './terminal-shell/terminal-shell.component';
import { TerminalResultComponent } from './terminal-result/terminal-result.component';

@Component({ standalone: true, template: '' })
class BlankComponent {}

const URL = 'http://localhost:8080/api/acquirer/payments';
const CARD = { name: 'Salma Alaoui', pan: '4970101234561234', expiry: '09/28', cvv: '123' };

/**
 * Ported from P1 Hanane's CFL-65 checkout spec: the card form moved to the terminal (A-05)
 * and the result to A-09, the rules are the same and still go through AcquirerPaymentService.
 */
describe('PaymentFlowService + A-09 result (CFL-65 payment result display)', () => {
  let flow: PaymentFlowService;
  let httpMock: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: '**', component: BlankComponent }]),
        provideHttpClient(),
        provideHttpClientTesting(),
        provideData(false)
      ]
    });
    TestBed.inject(CartService).clear();
    TestBed.inject(CartService).addProduct(DEMO_PRODUCTS[0]);
    flow = TestBed.inject(PaymentFlowService);
    httpMock = TestBed.inject(HttpTestingController);
    flow.startFromCart();
  });

  afterEach(() => httpMock.verify());

  /** Pays, answers the POST with `answer`, waits for the processing animation, renders A-09. */
  function payAndRender(answer: (req: ReturnType<HttpTestingController['expectOne']>) => void): string {
    flow.payByCard({ ...CARD });
    tick(450);
    const req = httpMock.expectOne(URL);
    answer(req);
    tick(3500);
    const fixture = TestBed.createComponent(TerminalResultComponent);
    fixture.detectChanges();
    return (fixture.nativeElement as HTMLElement).textContent ?? '';
  }

  it('sends the cart amount, the client transactionId and an idempotency key', fakeAsync(() => {
    payAndRender((req) => {
      const body = req.request.body as CreatePaymentRequest;
      expect(body.amountMinor).toBe(DEMO_PRODUCTS[0].priceMinor);
      expect(body.transactionId).toBe(flow.transactionId());
      expect(body.idempotencyKey).toBeTruthy();
      expect(body.channel).toBe('ECOMMERCE');
      req.flush({ transactionId: flow.transactionId(), status: 'AUTORISEE', authorizationCode: 'AUTH99', amountMinor: body.amountMinor, currency: 'MAD', respondedAt: '2026-12-15T13:00:00Z' });
    });
  }));

  it('displays accepted payment with authorization code and empties the cart', fakeAsync(() => {
    const text = payAndRender((req) => req.flush({
      transactionId: 'tx-accepted-1', status: 'AUTORISEE', authorizationCode: 'AUTH99', maskedPan: '497010******1234',
      amountMinor: 49900, currency: 'MAD', respondedAt: '2026-12-15T13:00:00Z'
    }));
    expect(text).toContain('Paiement autorisé');
    expect(text).toContain('AUTH99');
    expect(text).toContain('497010******1234');
    expect(TestBed.inject(CartService).items().length).toBe(0);
  }));

  it('displays refused payment with readable French motif for every common refusal code', fakeAsync(() => {
    const codes: RefusalCode[] = ['SOLDE_INSUFFISANT', 'CARTE_BLOQUEE', 'CARTE_EXPIREE', 'PLAFOND_DEPASSE', 'OTP_INVALIDE', 'SUSPICION_FRAUDE', 'BANQUE_INDISPONIBLE', 'CVV_INVALIDE', 'CARTE_INCONNUE'];
    for (const code of codes) {
      const text = payAndRender((req) => req.flush({
        transactionId: `tx-refused-${code}`, status: 'REFUSEE', refusalCode: code, amountMinor: 49900, currency: 'MAD', respondedAt: '2026-12-15T13:00:00Z'
      }));
      expect(text).toContain('Paiement refusé');
      expect(text).toContain(code);
      expect(text).toContain(refusalMessage(code));
      expect(text).not.toContain('Paiement autorisé');
      expect(TestBed.inject(CartService).items().length).toBe(1);
      flow.restart();
      tick();
    }
  }));

  function refuse(code: RefusalCode): string {
    return payAndRender((req) => req.flush({
      transactionId: flow.transactionId(), status: 'REFUSEE', refusalCode: code, amountMinor: 49900, currency: 'MAD', respondedAt: '2026-12-15T13:00:00Z'
    }));
  }

  it('after a wrong CVV, "Corriger" reopens the form filled except the CVV, as a new payment of the same amount', fakeAsync(() => {
    const amount = flow.amountMinor();
    const refusedId = flow.transactionId();
    expect(refuse('CVV_INVALIDE')).toContain('Corriger la saisie');

    flow.correct();
    tick();
    const form = TestBed.createComponent(TerminalFormComponent);
    form.detectChanges();

    const card = TestBed.inject(TerminalCardState);
    expect([card.name(), card.pan(), card.expiry()]).toEqual([CARD.name, CARD.pan, CARD.expiry]);
    expect((form.nativeElement.querySelector('input[type="password"]') as HTMLInputElement).value).toBe('');
    expect(flow.amountMinor()).toBe(amount);
    expect(flow.fromShop()).toBeTrue();
    expect(flow.transactionId()).not.toBe(refusedId);
    // Read once: opening the form again shows nothing of the old card.
    expect(flow.takePrefill()).toBeNull();
  }));

  it('does not offer to correct a refusal that is not a typing mistake, and forgets the card', fakeAsync(() => {
    const text = refuse('SOLDE_INSUFFISANT');
    expect(text).not.toContain('Corriger la saisie');
    expect(text).toContain('Essayer une autre carte');
    flow.correct();
    tick();
    expect(flow.takePrefill()).toBeNull();
  }));

  it('forgets the refused card when the result screen is left', fakeAsync(() => {
    refuse('CVV_INVALIDE');
    flow.forgetRefusedCard();
    flow.correct();
    tick();
    expect(flow.takePrefill()).toBeNull();
  }));

  it('goes back to the cart, still full, when a shop payment is cancelled', fakeAsync(() => {
    expect(refuse('CVV_INVALIDE')).toContain('Retour au panier');
    flow.cancel();
    tick();
    expect(TestBed.inject(Router).url).toBe('/panier');
    expect(TestBed.inject(CartService).items().length).toBe(1);
  }));

  it('fills the form again without the CVV after a technical error', fakeAsync(() => {
    flow.payByCard({ ...CARD });
    tick(450);
    httpMock.expectOne(URL).flush({}, { status: 500, statusText: 'Server Error' });
    tick(3500);
    expect(flow.step()).toBe('form');
    expect(flow.takePrefill()).toEqual({ name: CARD.name, pan: CARD.pan, expiry: CARD.expiry });
  }));

  it('displays pending status when EN_ATTENTE and never marks as accepted', fakeAsync(() => {
    const text = payAndRender((req) => req.flush({ transactionId: 'tx-pending-1', status: 'EN_ATTENTE', amountMinor: 49900, currency: 'MAD', respondedAt: '2026-12-15T13:00:00Z' }));
    expect(text).toContain('Paiement en cours de vérification');
    expect(text).not.toContain('Paiement autorisé');
    flow.stopPolling();
    discardPeriodicTasks();
  }));

  it('keeps payment EN_ATTENTE on gateway timeout (504) and never accepts by default', fakeAsync(() => {
    const text = payAndRender((req) => req.flush('Gateway Timeout', { status: 504, statusText: 'Gateway Timeout' }));
    expect(flow.status()).toBe('EN_ATTENTE');
    expect(text).toContain('Paiement en cours de vérification');
    expect(text).not.toContain('Paiement autorisé');
    // The timeout answer arrives at once, so polling GET /payments/{id} has already started.
    httpMock.match((r) => r.method === 'GET').forEach((r) => r.flush({ transactionId: flow.transactionId(), status: 'EN_ATTENTE', amountMinor: 49900, currency: 'MAD', respondedAt: '2026-12-15T13:00:03Z' }));
    expect(flow.status()).toBe('EN_ATTENTE');
    flow.stopPolling();
    discardPeriodicTasks();
  }));

  it('polls the status every 3 s while EN_ATTENTE and stops on a final answer', fakeAsync(() => {
    payAndRender((req) => req.flush({ transactionId: flow.transactionId(), status: 'EN_ATTENTE', amountMinor: 49900, currency: 'MAD', respondedAt: '2026-12-15T13:00:00Z' }));
    tick(3000);
    httpMock.expectOne(`${URL}/${flow.transactionId()}`).flush({ transactionId: flow.transactionId(), status: 'AUTORISEE', authorizationCode: 'LATE01', amountMinor: 49900, currency: 'MAD', respondedAt: '2026-12-15T13:00:05Z' });
    expect(flow.status()).toBe('AUTORISEE');
    tick(3000);
    httpMock.expectNone(`${URL}/${flow.transactionId()}`);
  }));

  it('resubmits the OTP with the SAME transactionId and idempotency key', fakeAsync(() => {
    flow.payByCard({ ...CARD });
    tick(450);
    const req = httpMock.expectOne(URL);
    const first = req.request.body as CreatePaymentRequest;
    req.flush({ transactionId: first.transactionId, status: 'OTP_REQUIRED', amountMinor: 49900, currency: 'MAD', respondedAt: '2026-12-15T13:00:00Z' });
    tick(3500);
    expect(flow.step()).toBe('otp');

    flow.submitOtp('123456');
    const second = httpMock.expectOne(URL);
    const body = second.request.body as CreatePaymentRequest;
    expect(body.transactionId).toBe(first.transactionId);
    expect(body.idempotencyKey).toBe(first.idempotencyKey);
    expect(body.otp).toBe('123456');
    second.flush({ transactionId: first.transactionId, status: 'AUTORISEE', authorizationCode: 'OTP001', amountMinor: 49900, currency: 'MAD', respondedAt: '2026-12-15T13:00:10Z' });
    expect(flow.status()).toBe('AUTORISEE');
    tick();
  }));

  it('stays on the OTP step with one attempt less when the issuer answers OTP_REQUIRED again', fakeAsync(() => {
    flow.payByCard({ ...CARD });
    tick(450);
    httpMock.expectOne(URL).flush({ transactionId: flow.transactionId(), status: 'OTP_REQUIRED', amountMinor: 49900, currency: 'MAD', respondedAt: '2026-12-15T13:00:00Z' });
    tick(3500);
    flow.submitOtp('000000');
    httpMock.expectOne(URL).flush({ transactionId: flow.transactionId(), status: 'OTP_REQUIRED', amountMinor: 49900, currency: 'MAD', respondedAt: '2026-12-15T13:00:05Z' });
    expect(flow.step()).toBe('otp');
    expect(flow.otpAttemptsLeft()).toBe(2);
    expect(flow.error()).toContain('Code incorrect');
    flow.submitOtp('111111');
    httpMock.expectOne(URL).flush({ transactionId: flow.transactionId(), status: 'REFUSEE', refusalCode: 'OTP_INVALIDE', amountMinor: 49900, currency: 'MAD', respondedAt: '2026-12-15T13:00:09Z' });
    expect(flow.status()).toBe('REFUSEE');
    expect(flow.step()).toBe('result');
    tick();
  }));
});

describe('PaymentFlowService — A-06 paiement par token (mock, contrat en attente)', () => {
  let flow: PaymentFlowService;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: '**', component: BlankComponent }]),
        provideData(true)
      ]
    });
    flow = TestBed.inject(PaymentFlowService);
    flow.ensureStarted();
  });

  it('autorise le paiement par jeton sans demander d’OTP', fakeAsync(() => {
    flow.payByQr('CTI1.tok_7Q2F.cry_93ab41');
    tick(4500);

    expect(flow.method()).toBe('qr');
    expect(flow.status()).toBe('AUTORISEE');
    expect(flow.step()).toBe('result');
    expect(flow.response()?.authorizationCode).toBeTruthy();
    expect(flow.otpAttemptsLeft()).toBe(3);
    expect(flow.maskedPan()).toBe('Portefeuille mobile');
    discardPeriodicTasks();
  }));
});
