import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { TransactionStatus } from '../../../core/models/payment.model';
import { STATUS_META } from '../../../core/models/status';

/** Shared transaction status badge. EN_ATTENTE pulses and never looks like a success. */
@Component({
  selector: 'app-status-badge',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './status-badge.component.html',
  styleUrl: './status-badge.component.scss'
})
export class StatusBadgeComponent {
  readonly status = input.required<TransactionStatus>();
  readonly label = input<string>();
  protected readonly meta = computed(() => STATUS_META[this.status()]);
}
