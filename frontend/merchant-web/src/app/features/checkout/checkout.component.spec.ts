import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RefusalCode, refusalMessage } from '../../core/models/payment.model';
import { CartService, DEMO_PRODUCTS } from '../../core/services/cart.service';
import { CheckoutComponent } from './checkout.component';

describe('CheckoutComponent (CFL-65 payment result display)', () => {
  let fixture: ComponentFixture<CheckoutComponent>;
  let httpMock: HttpTestingController;
  let cart: CartService;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [CheckoutComponent],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()]
    }).compileComponents();

    cart = TestBed.inject(CartService);
    cart.addProduct(DEMO_PRODUCTS[0]);
    httpMock = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(CheckoutComponent);
    fixture.detectChanges();
  });

  afterEach(() => {
    httpMock.verify();
  });

  function fillValidCardAndSubmit(): void {
    const component = fixture.componentInstance as unknown as {
      cardForm: { setValue: (v: { pan: string; expiry: string; cvv: string }) => void };
      submitPayment: () => void;
    };
    component.cardForm.setValue({
      pan: '4970101234561234',
      expiry: '09/28',
      cvv: '123'
    });
    component.submitPayment();
  }

  it('displays accepted payment with authorization code', () => {
    fillValidCardAndSubmit();

    const req = httpMock.expectOne('http://localhost:8080/api/acquirer/payments');
    req.flush({
      transactionId: 'tx-accepted-1',
      status: 'AUTORISEE',
      authorizationCode: 'AUTH99',
      maskedPan: '497010******1234',
      amountMinor: 49900,
      currency: 'MAD',
      respondedAt: '2026-12-15T13:00:00Z'
    });
    fixture.detectChanges();

    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Paiement accepté');
    expect(text).toContain('AUTH99');
    expect(text).toContain('tx-accepted-1');
  });

  it('displays refused payment with readable French motif for every common refusal code', () => {
    const codes: RefusalCode[] = [
      'SOLDE_INSUFFISANT',
      'CARTE_BLOQUEE',
      'CARTE_EXPIREE',
      'PLAFOND_DEPASSE',
      'OTP_INVALIDE',
      'SUSPICION_FRAUDE',
      'BANQUE_INDISPONIBLE',
      'CVV_INVALIDE',
      'CARTE_INCONNUE'
    ];

    for (const code of codes) {
      fillValidCardAndSubmit();
      const req = httpMock.expectOne('http://localhost:8080/api/acquirer/payments');
      req.flush({
        transactionId: `tx-refused-${code}`,
        status: 'REFUSEE',
        refusalCode: code,
        amountMinor: 49900,
        currency: 'MAD',
        respondedAt: '2026-12-15T13:00:00Z'
      });
      fixture.detectChanges();

      const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
      expect(text).toContain('Paiement refusé');
      expect(text).toContain(code);
      expect(text).toContain(refusalMessage(code));
      expect(text).not.toContain('Paiement accepté');

      (fixture.componentInstance as unknown as { retryWithNewKey: () => void }).retryWithNewKey();
      fixture.detectChanges();
    }
  });

  it('displays pending status when EN_ATTENTE and never marks as accepted', () => {
    fillValidCardAndSubmit();

    const req = httpMock.expectOne('http://localhost:8080/api/acquirer/payments');
    req.flush({
      transactionId: 'tx-pending-1',
      status: 'EN_ATTENTE',
      amountMinor: 49900,
      currency: 'MAD',
      respondedAt: '2026-12-15T13:00:00Z'
    });
    fixture.detectChanges();

    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Paiement en attente');
    expect(text).not.toContain('Paiement accepté');
  });

  it('keeps payment EN_ATTENTE on gateway timeout (504) and never accepts by default', () => {
    fillValidCardAndSubmit();

    const req = httpMock.expectOne('http://localhost:8080/api/acquirer/payments');
    req.flush('Gateway Timeout', { status: 504, statusText: 'Gateway Timeout' });
    fixture.detectChanges();

    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Paiement en attente');
    expect(text).not.toContain('Paiement accepté');
  });
});
