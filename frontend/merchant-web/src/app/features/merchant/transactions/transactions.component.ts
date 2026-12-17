import { Component, OnDestroy, OnInit, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Subject, Subscription, debounceTime } from 'rxjs';
import { FrDatePipe, MadPipe, formatDate } from '../../../core/format';
import { MerchantTransaction, Page } from '../../../core/models/merchant.model';
import { TransactionStatus, formatAmount, parseAmountToMinor } from '../../../core/models/payment.model';
import { ALL_STATUSES, STATUS_META } from '../../../core/models/status';
import { MerchantApi } from '../../../data/merchant/merchant.api';
import { errorMessage } from '../../../data/missing-endpoint';
import { StatusBadgeComponent } from '../../../shared/ui/status-badge/status-badge.component';
import { MerchantContext, downloadCsv, isoDay } from '../merchant-context';

const PAGE_SIZE = 12;

/** A-11 · Transactions — /marchand/transactions (P2 Mohamed). Data: MISSING-ENDPOINT MER-02. */
@Component({
  selector: 'app-transactions',
  standalone: true,
  imports: [RouterLink, MadPipe, FrDatePipe, StatusBadgeComponent],
  templateUrl: './transactions.component.html',
  styleUrl: './transactions.component.scss'
})
export class TransactionsComponent implements OnInit, OnDestroy {
  private readonly api = inject(MerchantApi);
  private readonly ctx = inject(MerchantContext);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  protected readonly statuses = ALL_STATUSES;

  protected readonly q = signal('');
  protected readonly status = signal<TransactionStatus | null>(null);
  protected readonly from = signal('');
  protected readonly to = signal('');
  protected readonly min = signal('');
  protected readonly max = signal('');
  protected readonly pageIndex = signal(0);
  protected readonly page = signal<Page<MerchantTransaction> | null>(null);
  protected readonly loading = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly hasFilters = computed(() => !!(this.q() || this.status() || this.from() || this.to() || this.min() || this.max()));
  /** Page numbers with -1 for "…": 1 2 3 … 12. */
  protected readonly pages = computed(() => {
    const p = this.page();
    if (!p) {
      return [];
    }
    const total = p.totalPages;
    const cur = p.number;
    const set = new Set([0, total - 1, cur - 1, cur, cur + 1].filter((n) => n >= 0 && n < total));
    const sorted = [...set].sort((a, b) => a - b);
    const out: number[] = [];
    sorted.forEach((n, i) => {
      if (i > 0 && n - sorted[i - 1] > 1) {
        out.push(-1);
      }
      out.push(n);
    });
    return out;
  });

  private readonly typed = new Subject<void>();
  private subs: Subscription[] = [];
  private req?: Subscription;

  ngOnInit(): void {
    const qp = this.route.snapshot.queryParamMap;
    this.q.set(qp.get('q') ?? '');
    const st = qp.get('statut') as TransactionStatus | null;
    this.status.set(st && ALL_STATUSES.includes(st) ? st : null);
    this.subs.push(this.typed.pipe(debounceTime(300)).subscribe(() => this.reload()));
    this.fetch();
  }

  ngOnDestroy(): void {
    this.subs.forEach((s) => s.unsubscribe());
    this.req?.unsubscribe();
  }

  protected label(s: TransactionStatus): string {
    return STATUS_META[s].label;
  }

  protected onQ(v: string): void {
    this.q.set(v);
    this.typed.next();
  }

  protected pick(s: TransactionStatus | null): void {
    this.status.set(s);
    this.reload();
  }

  protected clear(): void {
    this.q.set('');
    this.status.set(null);
    this.from.set('');
    this.to.set('');
    this.min.set('');
    this.max.set('');
    this.reload();
  }

  protected go(n: number): void {
    this.pageIndex.set(n);
    this.fetch();
  }

  protected reload(): void {
    this.pageIndex.set(0);
    this.fetch();
  }

  protected open(id: string): void {
    void this.router.navigate(['/marchand/transactions', id]);
  }

  protected exportCsv(): void {
    const rows = this.page()?.content ?? [];
    downloadCsv(`cartati-transactions-${isoDay(new Date())}.csv`, ['Date', 'Référence', 'Carte', 'Terminal', 'Statut', 'Montant (MAD)'],
      rows.map((t) => [formatDate(t.createdAt), t.reference, t.maskedPan, t.terminalLabel, STATUS_META[t.status].label, formatAmount(t.amountMinor)]));
  }

  private fetch(): void {
    this.loading.set(true);
    this.error.set(null);
    this.req?.unsubscribe();
    const toMinor = (v: string) => (v.trim() ? parseAmountToMinor(v) ?? undefined : undefined);
    this.req = this.api.transactions(this.ctx.id(), {
      q: this.q().trim() || undefined,
      status: this.status() ?? undefined,
      from: this.from() ? new Date(`${this.from()}T00:00:00`).toISOString() : undefined,
      to: this.to() ? new Date(`${this.to()}T23:59:59`).toISOString() : undefined,
      minMinor: toMinor(this.min()),
      maxMinor: toMinor(this.max()),
      page: this.pageIndex(),
      size: PAGE_SIZE
    }).subscribe({
      next: (p) => {
        this.page.set(p);
        this.loading.set(false);
      },
      error: (e) => {
        this.loading.set(false);
        this.error.set(errorMessage(e, 'Liste des transactions indisponible.'));
      }
    });
  }
}
