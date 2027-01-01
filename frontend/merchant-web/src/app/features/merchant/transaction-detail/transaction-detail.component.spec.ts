import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { MerchantTransactionDetail } from '../../../core/models/merchant.model';
import { MerchantApi } from '../../../data/merchant/merchant.api';
import { PaymentApi } from '../../../data/payment/payment.api';
import { MerchantContext } from '../merchant-context';
import { TransactionDetailComponent } from './transaction-detail.component';

const TX: MerchantTransactionDetail = {
  transactionId: 'tx-1', reference: 'TX-1', createdAt: '2026-12-30T10:00:00Z', maskedPan: '497010******1234',
  terminalLabel: 'Boutique', channel: 'ECOMMERCE', status: 'CAPTUREE',
  amountMinor: 10000, currency: 'MAD', capturedMinor: 10000, refundedMinor: 0, timeline: [], refunds: []
};
const TIMEOUT = { status: 504, error: { detail: 'Switch refund call timed out' } };

/** CFL-170: after a timeout the same refund is sent again, never a new one. */
describe('TransactionDetailComponent refund', () => {
  let api: jasmine.SpyObj<MerchantApi>;
  let fixture: ComponentFixture<TransactionDetailComponent>;
  let page: HTMLElement;

  beforeEach(() => {
    api = jasmine.createSpyObj<MerchantApi>('MerchantApi', ['transaction', 'refund']);
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: MerchantApi, useValue: api },
        { provide: PaymentApi, useValue: {} },
        { provide: MerchantContext, useValue: { id: () => 'merchant-1' } }
      ]
    });
  });

  function open(tx: MerchantTransactionDetail): void {
    api.transaction.and.returnValue(of(tx));
    fixture = TestBed.createComponent(TransactionDetailComponent);
    fixture.componentRef.setInput('id', 'tx-1');
    fixture.detectChanges();
    page = fixture.nativeElement as HTMLElement;
  }

  function button(label: string): HTMLButtonElement | undefined {
    return Array.from(page.querySelectorAll('button')).find((b) => b.textContent?.trim() === label);
  }

  function click(label: string): void {
    const b = button(label);
    expect(b).withContext(label).toBeDefined();
    b?.click();
    fixture.detectChanges();
  }

  function typeAmount(value: string): void {
    const field = page.querySelector('input[aria-label="Montant à rembourser"]') as HTMLInputElement;
    field.value = value;
    field.dispatchEvent(new Event('input'));
    fixture.detectChanges();
  }

  it('sends the same refundId and amount again after a timeout, even if the window was closed', () => {
    open(TX);
    click('Rembourser');
    typeAmount('30');
    click('Continuer');
    api.refund.and.callFake((_m, r) => {
      api.transaction.and.returnValue(of({ ...TX, pendingRefund: { refundId: r.refundId, amountMinor: r.amountMinor } }));
      return throwError(() => TIMEOUT);
    });
    click('Confirmer le remboursement');
    expect(page.textContent).toContain('Switch refund call timed out');
    expect(button('Modifier')).toBeUndefined();

    (page.querySelector('button[aria-label="Fermer"]') as HTMLButtonElement).click();
    fixture.detectChanges();
    click('Reprendre le remboursement');
    api.refund.and.returnValue(of({ ...TX, refundedMinor: 3000 }));
    click('Confirmer le remboursement');

    const [first, second] = api.refund.calls.allArgs().map((args) => args[1]);
    expect(second).toEqual(first);
    expect(second.amountMinor).toBe(3000);
    expect(page.textContent).toContain('Remboursement envoyé');
  });

  it('keeps the same refundId when the page cannot be read again after the error', () => {
    open(TX);
    click('Rembourser');
    typeAmount('30');
    click('Continuer');
    api.refund.and.returnValue(throwError(() => TIMEOUT));
    api.transaction.and.returnValue(throwError(() => ({ status: 0 })));
    click('Confirmer le remboursement');
    (page.querySelector('button[aria-label="Fermer"]') as HTMLButtonElement).click();
    fixture.detectChanges();
    click('Rembourser');
    click('Confirmer le remboursement');

    const ids = api.refund.calls.allArgs().map((args) => args[1].refundId);
    expect(ids.length).toBe(2);
    expect(ids[1]).toBe(ids[0]);
  });

  it('uses a new refundId after a certain refusal', () => {
    open(TX);
    api.refund.and.returnValue(throwError(() => ({ status: 409, error: { detail: 'Refusé' } })));
    for (let i = 0; i < 2; i++) {
      if (i === 0) {
        click('Rembourser');
      }
      typeAmount('30');
      click('Continuer');
      click('Confirmer le remboursement');
      expect(page.textContent).toContain('Refusé');
    }
    const ids = api.refund.calls.allArgs().map((args) => args[1].refundId);
    expect(ids[1]).not.toBe(ids[0]);
  });

  it('tells a partial refund from the capture and from the total refund in the history', () => {
    open({
      ...TX, status: 'REMBOURSEE', refundedMinor: 10000, timeline: [
        { status: 'CAPTUREE', at: '2026-12-30T10:00:00Z', detail: null as unknown as string },
        { status: 'CAPTUREE', at: '2026-12-30T10:10:00Z', detail: 'Remboursement partiel RF-1' },
        { status: 'REMBOURSEE', at: '2026-12-30T10:20:00Z', detail: 'Remboursement total RF-2' }
      ]
    });

    const labels = Array.from(page.querySelectorAll('.tl-dot'))
      .map((dot) => dot.parentElement?.nextElementSibling?.querySelector('b')?.textContent);
    expect(labels).toEqual(['Encaissée', 'Remboursement partiel', 'Remboursée']);
  });
});
