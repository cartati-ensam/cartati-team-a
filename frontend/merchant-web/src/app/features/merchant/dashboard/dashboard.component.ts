import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { FrDatePipe, MadPipe, formatDate } from '../../../core/format';
import { MerchantDashboard } from '../../../core/models/merchant.model';
import { formatAmount } from '../../../core/models/payment.model';
import { STATUS_META } from '../../../core/models/status';
import { MerchantApi } from '../../../data/merchant/merchant.api';
import { errorMessage } from '../../../data/missing-endpoint';
import { StatusBadgeComponent } from '../../../shared/ui/status-badge/status-badge.component';
import { MerchantContext, downloadCsv, longFrDate } from '../merchant-context';

/** A-10 · Tableau de bord — /marchand (P2 Mohamed). Data: MISSING-ENDPOINT MER-06. */
@Component({
  selector: 'app-dashboard',
  standalone: true,
  imports: [RouterLink, MadPipe, FrDatePipe, StatusBadgeComponent],
  templateUrl: './dashboard.component.html',
  styleUrl: './dashboard.component.scss'
})
export class DashboardComponent implements OnInit {
  private readonly api = inject(MerchantApi);
  private readonly router = inject(Router);
  protected readonly ctx = inject(MerchantContext);
  protected readonly today = longFrDate();
  protected readonly data = signal<MerchantDashboard | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly q = signal('');

  protected readonly firstName = computed(() => (this.ctx.merchant()?.contact ?? 'Mohamed').split(/[\s·]/)[0]);
  protected readonly total7 = computed(() => (this.data()?.last7Days ?? []).reduce((s, d) => s + d.amountMinor, 0));
  protected readonly bars = computed(() => {
    const days = this.data()?.last7Days ?? [];
    const max = Math.max(1, ...days.map((d) => d.amountMinor));
    return days.map((d) => ({ ...d, h: Math.round((d.amountMinor / max) * 100), k: `${(d.amountMinor / 100000).toFixed(1).replace('.', ',')} k` }));
  });
  protected readonly mix = computed(() => {
    const list = (this.data()?.statusMix ?? []).filter((m) => m.count > 0 || m.status !== 'OTP_REQUIRED');
    const max = Math.max(1, ...list.map((m) => m.count));
    return list.map((m) => ({ ...m, p: Math.round((m.count / max) * 100), color: STATUS_META[m.status].color }));
  });

  ngOnInit(): void {
    this.ctx.load();
    this.load();
  }

  protected load(): void {
    this.error.set(null);
    this.api.dashboard(this.ctx.id()).subscribe({
      next: (d) => this.data.set(d),
      error: (e) => this.error.set(errorMessage(e, 'Tableau de bord indisponible.'))
    });
  }

  protected abs(n: number): number {
    return Math.abs(n);
  }

  protected pct(n: number): string {
    return n.toFixed(1).replace('.', ',');
  }

  protected search(e: Event): void {
    e.preventDefault();
    void this.router.navigate(['/marchand/transactions'], { queryParams: { q: this.q().trim() || null } });
  }

  protected open(id: string): void {
    void this.router.navigate(['/marchand/transactions', id]);
  }

  protected exportCsv(): void {
    const d = this.data();
    if (!d) {
      return;
    }
    downloadCsv('cartati-dernieres-transactions.csv', ['Date', 'Référence', 'Carte', 'Terminal', 'Statut', 'Montant (MAD)'],
      d.latest.map((t) => [formatDate(t.createdAt), t.reference, t.maskedPan, t.terminalLabel, STATUS_META[t.status].label, formatAmount(t.amountMinor)]));
  }
}
