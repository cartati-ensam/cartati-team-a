import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { provideData } from '../../../data/data.providers';
import { PaymentFlowService } from '../payment-flow.service';
import { DEMO_WALLET_QR, parseWalletQr, TerminalFormComponent } from './terminal-form.component';

/** A-06: le terminal simulé lit le QR du portefeuille puis l'envoie dans le flux de paiement. */
describe('TerminalFormComponent — lecture du QR portefeuille (PAY-02, mock)', () => {
  let fixture: ComponentFixture<TerminalFormComponent>;
  let flow: PaymentFlowService;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideData(true)] });
    fixture = TestBed.createComponent(TerminalFormComponent);
    fixture.componentRef.setInput('mode', 'qr');
    flow = TestBed.inject(PaymentFlowService);
    fixture.detectChanges();
  });

  function qrInput(): HTMLInputElement {
    return fixture.nativeElement.querySelector('input[aria-label="Code QR"]') as HTMLInputElement;
  }

  function payButton(): HTMLButtonElement {
    return fixture.nativeElement.querySelector('button.btn-mer') as HTMLButtonElement;
  }

  it('parse le format CTI1.tok_….cry_… et refuse un code illisible', () => {
    expect(parseWalletQr(DEMO_WALLET_QR)).toEqual({ token: '7Q2F', cryptogram: '93ab41' });
    expect(parseWalletQr('4970101201561234')).toBeNull();
    expect(parseWalletQr('CTI1.tok_.cry_93ab41')).toBeNull();
  });

  it('lit le QR avec le bouton de simulation et l’envoie au flux de paiement', () => {
    const payByQr = spyOn(flow, 'payByQr');

    (fixture.nativeElement.querySelector('.scan-btn') as HTMLButtonElement).click();
    fixture.detectChanges();

    expect(qrInput().value).toBe(DEMO_WALLET_QR);
    expect((fixture.nativeElement.textContent ?? '')).toContain('QR lu · jeton 7Q2F · cryptogramme 93ab41');
    expect(payButton().disabled).toBeFalse();

    payButton().click();
    expect(payByQr).toHaveBeenCalledOnceWith(DEMO_WALLET_QR);
  });

  it('accepte un QR collé et empêche le paiement d’un code invalide', () => {
    const payByQr = spyOn(flow, 'payByQr');

    qrInput().value = 'CTI1.tok_ABCD.cry_1234';
    qrInput().dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(payButton().disabled).toBeFalse();

    qrInput().value = 'QR illisible';
    qrInput().dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(payButton().disabled).toBeTrue();
    expect(fixture.nativeElement.textContent).toContain('QR illisible : format attendu');

    payButton().click();
    expect(payByQr).not.toHaveBeenCalled();
  });
});
