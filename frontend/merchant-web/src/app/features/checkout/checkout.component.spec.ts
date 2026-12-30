import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { CartService, DEMO_PRODUCTS } from '../../core/services/cart.service';
import { provideData } from '../../data/data.providers';
import { PaymentFlowService } from '../terminal/payment-flow.service';
import { CheckoutComponent } from './checkout.component';

/** A-04 · Récapitulatif. The payment result tests (CFL-65) moved to payment-flow.service.spec.ts. */
describe('CheckoutComponent (A-04)', () => {
  let fixture: ComponentFixture<CheckoutComponent>;
  let flow: PaymentFlowService;

  beforeEach(async () => {
    sessionStorage.clear();
    await TestBed.configureTestingModule({
      imports: [CheckoutComponent],
      providers: [provideRouter([]), provideData(true)]
    }).compileComponents();
    TestBed.inject(CartService).addProduct(DEMO_PRODUCTS[0], 2);
    flow = TestBed.inject(PaymentFlowService);
    fixture = TestBed.createComponent(CheckoutComponent);
    fixture.detectChanges();
  });

  it('builds the order from the cart and creates the transactionId', () => {
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(flow.amountMinor()).toBe(DEMO_PRODUCTS[0].priceMinor * 2);
    expect(flow.channel()).toBe('ECOMMERCE');
    expect(text).toContain(DEMO_PRODUCTS[0].name);
    expect(text).toContain(flow.transactionId());
  });

  it('switches the call to action with the payment method', () => {
    flow.setMethod('qr');
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('par QR');
  });
});
