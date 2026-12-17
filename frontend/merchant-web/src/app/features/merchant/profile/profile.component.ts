import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { Terminal } from '../../../core/models/merchant.model';
import { MerchantApi } from '../../../data/merchant/merchant.api';
import { errorMessage } from '../../../data/missing-endpoint';
import { MerchantContext } from '../merchant-context';

/**
 * A-16 · Mon commerce — /marchand/profil (P2 Mohamed). Read only.
 * Real: GET /api/merchants/{id}, GET /api/merchants/{id}/terminals. "Which merchant is mine" = MER-01.
 */
@Component({
  selector: 'app-profile',
  standalone: true,
  templateUrl: './profile.component.html',
  styleUrl: './profile.component.scss'
})
export class ProfileComponent implements OnInit {
  private readonly api = inject(MerchantApi);
  protected readonly ctx = inject(MerchantContext);
  protected readonly terminals = signal<Terminal[]>([]);
  protected readonly termError = signal<string | null>(null);
  protected readonly activeCount = computed(() => this.terminals().filter((t) => t.status === 'ACTIVE').length);

  ngOnInit(): void {
    this.ctx.load();
    this.api.terminals(this.ctx.id()).subscribe({
      next: (list) => this.terminals.set(list),
      error: (e) => this.termError.set(errorMessage(e, 'Terminaux indisponibles.'))
    });
  }
}
