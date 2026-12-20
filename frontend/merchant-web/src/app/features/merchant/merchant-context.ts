import { Injectable, computed, inject, signal } from '@angular/core';
import { CanActivateChildFn } from '@angular/router';
import { Observable, catchError, map, of, shareReplay, tap } from 'rxjs';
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
  private pending: Observable<boolean> | null = null;

  /**
   * Loads the merchant of the logged-in user (MER-01, GET /api/merchants/me) once.
   * Always completes with true: if it fails, the pages show the error of their own call.
   */
  ensureLoaded(): Observable<boolean> {
    if (this.merchant()) {
      return of(true);
    }
    if (!this.pending) {
      this.pending = this.api.me().pipe(
        tap((m) => this.merchant.set(m)),
        map(() => true),
        catchError(() => {
          this.pending = null;
          return of(true);
        }),
        shareReplay(1)
      );
    }
    return this.pending;
  }

  load(): void {
    this.ensureLoaded().subscribe();
  }
}

/**
 * The merchant pages call the API with ctx.id(): load the merchant before any of them opens,
 * otherwise the first call would go out with the demo id and get a 403 in HTTP mode.
 */
export const merchantLoadedGuard: CanActivateChildFn = () => inject(MerchantContext).ensureLoaded();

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
