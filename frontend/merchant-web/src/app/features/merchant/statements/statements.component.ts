import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FrDatePipe, MadPipe, formatDate } from '../../../core/format';
import { DailyStatement, StatementLine } from '../../../core/models/merchant.model';
import { formatAmount } from '../../../core/models/payment.model';
import { STATUS_META } from '../../../core/models/status';
import { MerchantApi } from '../../../data/merchant/merchant.api';
import { errorMessage } from '../../../data/missing-endpoint';
import { StatusBadgeComponent } from '../../../shared/ui/status-badge/status-badge.component';
import { FR_DAYS, MerchantContext, downloadCsv, isoDay } from '../merchant-context';

/**
 * A-15 · Relevés — /marchand/releves (P2 Mohamed). Data: MISSING-ENDPOINT MER-05.
 * CSV is built in the browser; PDF uses the browser print dialog ("Enregistrer en PDF") on a print layout.
 */
@Component({
  selector: 'app-statements',
  standalone: true,
  imports: [MadPipe, FrDatePipe, StatusBadgeComponent],
  templateUrl: './statements.component.html',
  styleUrl: './statements.component.scss'
})
export class StatementsComponent implements OnInit {
  private readonly api = inject(MerchantApi);
  protected readonly ctx = inject(MerchantContext);
  protected readonly days = Array.from({ length: 7 }, (_, i) => {
    const d = new Date();
    d.setDate(d.getDate() - (6 - i));
    return { iso: isoDay(d), n: d.getDate(), w: FR_DAYS[d.getDay()] };
  });
  protected readonly date = signal(this.days[6].iso);
  protected readonly st = signal<DailyStatement | null>(null);
  protected readonly loading = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly fileBase = computed(() => `cartati-releve-${this.date()}`);

  ngOnInit(): void {
    this.ctx.load();
    this.load();
  }

  protected select(iso: string): void {
    if (!iso) {
      return;
    }
    this.date.set(iso);
    this.load();
  }

  protected load(): void {
    this.loading.set(true);
    this.error.set(null);
    this.api.statement(this.ctx.id(), this.date()).subscribe({
      next: (s) => {
        this.st.set(s);
        this.loading.set(false);
      },
      error: (e) => {
        this.loading.set(false);
        this.error.set(errorMessage(e, 'Relevé indisponible.'));
      }
    });
  }

  protected signed(o: StatementLine): string {
    if (o.signedMinor > 0) {
      return `+ ${formatAmount(o.signedMinor)}`;
    }
    if (o.signedMinor < 0) {
      return `− ${formatAmount(-o.signedMinor)}`;
    }
    return formatAmount(o.amountMinor);
  }

  protected lineColor(o: StatementLine): string {
    return o.signedMinor < 0 ? '#6D28D9' : o.signedMinor > 0 ? '#121A33' : '#5F6884';
  }

  protected exportCsv(): void {
    const s = this.st();
    if (!s) {
      return;
    }
    downloadCsv(`${this.fileBase()}.csv`, ['Heure', 'Référence', 'Type', 'Carte', 'Statut', 'Montant (MAD)'], [
      ...s.lines.map((o) => [formatDate(o.time, 'time'), o.reference, o.type, o.maskedPan, STATUS_META[o.status].label, this.signed(o)]),
      [],
      ['', '', '', '', 'Encaissé', formatAmount(s.capturedMinor)],
      ['', '', '', '', 'Remboursé', formatAmount(-s.refundedMinor)],
      ['', '', '', '', 'Net du jour', formatAmount(s.netMinor)]
    ]);
  }

  protected print(): void {
    window.print();
  }
}
