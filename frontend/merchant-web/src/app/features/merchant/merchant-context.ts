import { Injectable, computed, inject, signal } from '@angular/core';
import { environment } from '../../../environments/environment';
import { Merchant } from '../../core/models/merchant.model';
import { MerchantApi } from '../../data/merchant/merchant.api';

/** The merchant of the logged-in user, loaded once for the whole merchant space. */
@Injectable({ providedIn: 'root' })
export class MerchantContext {
  private readonly api = inject(MerchantApi);
  readonly merchant = signal<Merchant | null>(null);
  readonly id = computed(() => this.merchant()?.id ?? environment.defaultMerchantId);
  readonly initials = computed(() =>
    (this.merchant()?.name ?? 'CARTATI').split(/\s+/).map((w) => w[0]).join('').slice(0, 2).toUpperCase());
  private loading = false;

  load(): void {
    if (this.merchant() || this.loading) {
      return;
    }
    this.loading = true;
    this.api.me().subscribe({
      next: (m) => this.merchant.set(m),
      error: () => (this.loading = false)
    });
  }
}

/** Client-side CSV export (UTF-8 with BOM so Excel shows accents). Never contains a full card number. */
export function downloadCsv(filename: string, header: string[], rows: (string | number)[][]): void {
  const esc = (v: string | number) => {
    const s = String(v);
    return /[";\n]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s;
  };
  const body = [header, ...rows].map((r) => r.map(esc).join(';')).join('\n');
  const url = URL.createObjectURL(new Blob(['﻿' + body], { type: 'text/csv;charset=utf-8' }));
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  a.click();
  URL.revokeObjectURL(url);
}

/** "2026-12-17" in local time. */
export function isoDay(d: Date): string {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

export const FR_DAYS = ['Dim', 'Lun', 'Mar', 'Mer', 'Jeu', 'Ven', 'Sam'];

export function longFrDate(d = new Date()): string {
  const s = d.toLocaleDateString('fr-FR', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' });
  return s.charAt(0).toUpperCase() + s.slice(1);
}
