import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { provideData } from '../../../data/data.providers';
import { PaymentFlowService } from '../payment-flow.service';
import { checkExpiry, DEMO_WALLET_QR, formatExpiry, parseWalletQr, TerminalFormComponent } from './terminal-form.component';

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
    // TPE: no amount until the cashier types one.
    typeAmount('249,90');
  });

  function typeAmount(text: string): void {
    const input = fixture.nativeElement.querySelector('input[aria-label="Montant à encaisser en dirhams"]') as HTMLInputElement;
    input.value = text;
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
  }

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

/**
 * Compatibilité Team A ↔ Team C : la carte virtuelle affichée par l'application client porte une
 * validité `dd/MM HH:mm`, alors que la carte classique et le backend attendant `MM/AA`.
 */
describe('TerminalFormComponent — expiration compatible Team C (dd/MM HH:mm)', () => {
  const NOW = new Date(2026, 11, 29, 12, 0, 0);

  it('formate les saisies MM/AA et dd/MM HH:mm', () => {
    expect(formatExpiry('1229')).toBe('12/29');
    expect(formatExpiry('12/29')).toBe('12/29');
    expect(formatExpiry('26120345')).toBe('26/12 03:45');
    expect(formatExpiry('26/12 03:45')).toBe('26/12 03:45');
    expect(formatExpiry('261203')).toBe('26/12 03');
    expect(formatExpiry('26')).toBe('26');
  });

  it('valide une validité Team C et la normalise en MM/AA pour le backend', () => {
    expect(checkExpiry('30/12 03:45', NOW)).toEqual({ state: 'valid', cardExpiry: '12/26' });
    expect(checkExpiry('01/01 03:45', NOW)).toEqual({ state: 'valid', cardExpiry: '01/27' });
    expect(checkExpiry('29/12 12:01', NOW)).toEqual({ state: 'valid', cardExpiry: '12/26' });
  });

  it('détecte une carte virtuelle expirée, une date impossible ou incomplète', () => {
    expect(checkExpiry('26/12 03:45', NOW)).toEqual({ state: 'expired', cardExpiry: '12/26' });
    expect(checkExpiry('29/12 12:00', NOW)).toEqual({ state: 'expired', cardExpiry: '12/26' });
    expect(checkExpiry('29/12 11:59', NOW)).toEqual({ state: 'expired', cardExpiry: '12/26' });
    expect(checkExpiry('30/02 03:45', NOW)).toEqual({ state: 'invalid' });
    expect(checkExpiry('31/04 03:45', NOW)).toEqual({ state: 'invalid' });
    expect(checkExpiry('26/12 25:00', NOW)).toEqual({ state: 'invalid' });
    expect(checkExpiry('26/12 03', NOW)).toEqual({ state: 'incomplete' });
    expect(checkExpiry('', NOW)).toEqual({ state: 'incomplete' });
  });

  it('conserve la compatibilité avec la carte physique MM/AA', () => {
    expect(checkExpiry('12/29', NOW)).toEqual({ state: 'valid', cardExpiry: '12/29' });
    expect(checkExpiry('12/26', NOW)).toEqual({ state: 'valid', cardExpiry: '12/26' });
    expect(checkExpiry('11/26', NOW)).toEqual({ state: 'expired', cardExpiry: '11/26' });
    expect(checkExpiry('13/29', NOW)).toEqual({ state: 'invalid' });
    expect(checkExpiry('12/2', NOW)).toEqual({ state: 'incomplete' });
  });

  describe('saisie et paiement', () => {
    let fixture: ComponentFixture<TerminalFormComponent>;
    let flow: PaymentFlowService;

    beforeEach(() => {
      TestBed.configureTestingModule({ providers: [provideRouter([]), provideData(true)] });
      fixture = TestBed.createComponent(TerminalFormComponent);
      fixture.componentRef.setInput('mode', 'card');
      flow = TestBed.inject(PaymentFlowService);
      fixture.detectChanges();
    });

    function input(autocomplete: string): HTMLInputElement {
      return fixture.nativeElement.querySelector(`input[autocomplete="${autocomplete}"]`) as HTMLInputElement;
    }

    function type(el: HTMLInputElement, value: string): void {
      el.value = value;
      el.dispatchEvent(new Event('input'));
      fixture.detectChanges();
    }

    function payButton(): HTMLButtonElement {
      return fixture.nativeElement.querySelector('button.btn-mer') as HTMLButtonElement;
    }

    function pad(n: number): string {
      return String(n).padStart(2, '0');
    }

    function teamCValidity(date: Date): string {
      return `${pad(date.getDate())}/${pad(date.getMonth() + 1)} ${pad(date.getHours())}:${pad(date.getMinutes())}`;
    }

    function amountInput(): HTMLInputElement {
      return fixture.nativeElement.querySelector('input[aria-label="Montant à encaisser en dirhams"]') as HTMLInputElement;
    }

    function fillCard(expiry: string, amount = '249,90'): void {
      type(amountInput(), amount);
      type(input('cc-name'), 'Salma Alaoui');
      type(input('cc-number'), '4970101201561234');
      type(input('cc-exp'), expiry);
      type(input('cc-csc'), '123');
    }

    it('TPE : pas de paiement tant que le caissier n’a pas saisi le montant', () => {
      fillCard('12/29', '');

      expect(flow.amountMinor()).toBe(0);
      expect(payButton().disabled).toBeTrue();
      expect(payButton().textContent).toContain('Saisissez le montant');
    });

    it('TPE : le montant saisi devient le montant du paiement (249,90 -> 24990 centimes)', () => {
      fillCard('12/29', '249,90');

      expect(flow.amountMinor()).toBe(24990);
      expect(payButton().disabled).toBeFalse();
      expect(payButton().textContent).toContain('249,90');
    });

    it('TPE : refuse un montant nul, illisible ou au-dessus du maximum', () => {
      for (const bad of ['0', '12,345', '1000000,01']) {
        fillCard('12/29', bad);
        expect(flow.amountMinor()).withContext(bad).toBe(0);
        expect(payButton().disabled).withContext(bad).toBeTrue();
        expect(fixture.nativeElement.querySelector('.hint-err')).withContext(bad).not.toBeNull();
      }
    });

    it('TPE : changer le montant crée une nouvelle transaction (même transactionId + autres données = 409)', () => {
      type(amountInput(), '100');
      const first = flow.transactionId();
      type(amountInput(), '150');

      expect(flow.amountMinor()).toBe(15000);
      expect(flow.transactionId()).not.toBe(first);
    });

    it('affiche le format dd/MM HH:mm collé depuis Team C sans fausse « Carte expirée »', () => {
      const until = new Date(Date.now() + 6 * 3600_000);
      const validity = teamCValidity(until);

      fillCard(validity);

      expect(input('cc-exp').value).toBe(validity);
      expect(fixture.nativeElement.textContent).not.toContain('Carte expirée');
      expect(payButton().disabled).toBeFalse();
    });

    it('envoie l’expiration normalisée MM/AA au flux de paiement', () => {
      const payByCard = spyOn(flow, 'payByCard');
      const until = new Date(Date.now() + 6 * 3600_000);
      fillCard(teamCValidity(until));

      payButton().click();

      expect(payByCard).toHaveBeenCalledOnceWith({
        name: 'Salma Alaoui',
        pan: '4970101201561234',
        expiry: `${pad(until.getMonth() + 1)}/${pad(until.getFullYear() % 100)}`,
        cvv: '123'
      });
    });

    it('bloque une carte virtuelle expirée avec le message adapté', () => {
      const payByCard = spyOn(flow, 'payByCard');
      const past = new Date(Date.now() - 3600_000);

      fillCard(teamCValidity(past));

      expect(fixture.nativeElement.textContent).toContain('Carte expirée');
      expect(payButton().disabled).toBeTrue();
      payButton().click();
      expect(payByCard).not.toHaveBeenCalled();
    });
  });
});
