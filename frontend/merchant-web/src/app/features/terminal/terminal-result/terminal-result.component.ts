import { Component, OnDestroy, computed, inject } from '@angular/core';
import { FrDatePipe, MadPipe, txReference } from '../../../core/format';
import { refusalMessage } from '../../../core/models/payment.model';
import { PaymentFlowService } from '../payment-flow.service';

/**
 * A-09 · Résultat — /paiement/resultat (P1 Hanane). Three distinct designs:
 * Autorisée, Refusée (human reason, never the raw code alone), En attente (polls every 3 s, NOT a success).
 */
@Component({
  selector: 'app-terminal-result',
  standalone: true,
  imports: [MadPipe, FrDatePipe],
  templateUrl: './terminal-result.component.html',
  styleUrl: './terminal-result.component.scss'
})
export class TerminalResultComponent implements OnDestroy {
  protected readonly flow = inject(PaymentFlowService);
  protected readonly res = this.flow.response;
  protected readonly status = computed(() => this.flow.status() ?? 'EN_ATTENTE');
  protected readonly reason = computed(() => refusalMessage(this.res()?.refusalCode));
  protected readonly ref = computed(() => txReference(this.flow.transactionId()));

  ngOnDestroy(): void {
    this.flow.stopPolling();
    this.flow.forgetRefusedCard();
  }
}
