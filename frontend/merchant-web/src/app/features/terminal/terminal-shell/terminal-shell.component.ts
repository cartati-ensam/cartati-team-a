import { Component, Injectable, computed, inject, signal } from '@angular/core';
import { RouterLink, RouterOutlet } from '@angular/router';
import { environment } from '../../../../environments/environment';
import { RefusalCode, refusalMessage } from '../../../core/models/payment.model';
import { DemoBank, DemoScenario } from '../../../data/payment/payment.api';
import { PaymentFlowService } from '../payment-flow.service';

/** What the card visual shows while the cashier types (A-05). Digits only, never logged or stored. */
@Injectable({ providedIn: 'root' })
export class TerminalCardState {
  readonly name = signal('');
  readonly pan = signal('');
  readonly expiry = signal('');
  readonly cvvLength = signal(0);
  readonly focus = signal<'' | 'pan' | 'cvv'>('');

  clear(): void {
    this.name.set('');
    this.pan.set('');
    this.expiry.set('');
    this.cvvLength.set(0);
    this.focus.set('');
  }
}

/** Terminal frame shared by A-05 to A-09: header with steps, live card on the left, panel on the right. */
@Component({
  selector: 'app-terminal-shell',
  standalone: true,
  imports: [RouterOutlet, RouterLink],
  templateUrl: './terminal-shell.component.html',
  styleUrl: './terminal-shell.component.scss'
})
export class TerminalShellComponent {
  protected readonly flow = inject(PaymentFlowService);
  protected readonly card = inject(TerminalCardState);
  protected readonly demo = inject(DemoBank);
  protected readonly useMocks = environment.useMocks;
  protected readonly scenarios: { key: DemoScenario; label: string; color: string }[] = [
    { key: 'ok', label: 'Autorisée', color: '#15803D' },
    { key: 'ko', label: 'Refusée', color: '#B91C1C' },
    { key: 'wait', label: 'En attente', color: '#B45309' },
    { key: 'otp', label: 'Code requis', color: '#1D4ED8' }
  ];
  protected readonly refusalCodes: RefusalCode[] = ['SOLDE_INSUFFISANT', 'CARTE_BLOQUEE', 'CARTE_EXPIREE', 'PLAFOND_DEPASSE', 'OTP_INVALIDE', 'SUSPICION_FRAUDE', 'BANQUE_INDISPONIBLE', 'CARTE_INCONNUE', 'CVV_INVALIDE'];
  protected readonly label = refusalMessage;

  protected readonly flipped = computed(() => this.card.focus() === 'cvv' && this.flow.step() === 'form');
  protected readonly nameShown = computed(() => (this.card.name() || this.flow.holderName() || 'NOM DU TITULAIRE').toUpperCase().slice(0, 22));

  /** Each typed digit fades in; missing digits stay as •. After submit, only the masked form is shown. */
  protected readonly panDigits = computed(() => {
    // While typing: the digits typed so far, then # for the missing ones. After submit: the masked form only.
    const source = this.flow.step() === 'form' ? this.card.pan() : this.flow.maskedPan().replace(/\D/g, '•');
    const chars = (source + '################').slice(0, 16);
    const out: { c: string; ghost: boolean }[] = [];
    [...chars].forEach((c, i) => {
      if (i > 0 && i % 4 === 0) {
        out.push({ c: ' ', ghost: false });
      }
      out.push({ c: c === '#' ? '•' : c, ghost: c === '#' });
    });
    return out;
  });

  protected readonly glow = computed(() => {
    const step = this.flow.step();
    if (step === 'proc') {
      return 'glow-proc';
    }
    if (step !== 'result') {
      return '';
    }
    return { AUTORISEE: 'glow-ok', REFUSEE: 'glow-ko', EN_ATTENTE: 'glow-wait' }[this.flow.status() as string] ?? '';
  });

  protected readonly caption = computed(() => {
    switch (this.flow.step()) {
      case 'proc': return 'Transmission sécurisée…';
      case 'otp': return 'En attente du code du client';
      case 'result':
        return this.flow.status() === 'AUTORISEE' ? 'Autorisée par la banque émettrice'
          : this.flow.status() === 'REFUSEE' ? 'Refusée par la banque émettrice' : 'Réponse de la banque en attente';
      default:
        return this.card.focus() === 'cvv' ? 'Le CVV se lit au verso' : 'La carte se remplit pendant la saisie';
    }
  });

  protected readonly steps = computed(() => {
    const idx = { form: 0, proc: 1, otp: 1, result: 2 }[this.flow.step()];
    return ['Saisie', 'Traitement', 'Résultat'].map((label, i) => ({ n: i + 1, label, done: i < idx, cur: i === idx }));
  });
}
