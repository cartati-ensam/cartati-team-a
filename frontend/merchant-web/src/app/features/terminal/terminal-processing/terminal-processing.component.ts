import { Component, computed, inject } from '@angular/core';
import { PaymentFlowService } from '../payment-flow.service';

/** A-07 · Traitement en cours — /paiement/traitement (P1 Hanane). Never shows success before the bank answers. */
@Component({
  selector: 'app-terminal-processing',
  standalone: true,
  templateUrl: './terminal-processing.component.html',
  styleUrl: './terminal-processing.component.scss'
})
export class TerminalProcessingComponent {
  private readonly flow = inject(PaymentFlowService);
  protected readonly phase = this.flow.phase;
  protected readonly text = computed(() =>
    ['Envoi à la banque…', 'Routage par le réseau CARTATI…', 'Vérification par la banque émettrice…'][this.phase()]);
  protected readonly pct = computed(() => [30, 65, 95][this.phase()]);
}
