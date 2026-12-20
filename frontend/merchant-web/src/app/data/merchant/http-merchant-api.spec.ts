import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { firstValueFrom } from 'rxjs';
import { DailyStatement, Merchant } from '../../core/models/merchant.model';
import { MerchantContext } from '../../features/merchant/merchant-context';
import { HttpMerchantApi, MerchantApi } from './merchant.api';

const GW = 'http://localhost:8080/api';
const MERCHANT_ID = 'aaaaaaaa-0000-0000-0000-000000000001';

describe('HttpMerchantApi', () => {
  let api: MerchantApi;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), { provide: MerchantApi, useClass: HttpMerchantApi }]
    });
    api = TestBed.inject(MerchantApi);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('MER-01: finds the merchant of the logged-in user with /merchants/me', () => {
    let got: Merchant | undefined;
    api.me().subscribe((m) => (got = m));
    const req = http.expectOne(`${GW}/merchants/me`);
    expect(req.request.method).toBe('GET');
    req.flush({ id: MERCHANT_ID, name: 'Shop', legalId: 'RC-1', status: 'ACTIVE', createdAt: '2026-12-20T10:00:00Z' });
    expect(got?.id).toBe(MERCHANT_ID);
  });

  it('MER-06: reads the dashboard of the merchant', () => {
    api.dashboard(MERCHANT_ID).subscribe();
    const req = http.expectOne(`${GW}/merchants/${MERCHANT_ID}/dashboard`);
    expect(req.request.method).toBe('GET');
    req.flush({});
  });

  it('MER-05: reads the statement of the day and shows the line types in French', () => {
    let got: DailyStatement | undefined;
    api.statement(MERCHANT_ID, '2026-12-20').subscribe((s) => (got = s));
    const req = http.expectOne((r) => r.url === `${GW}/merchants/${MERCHANT_ID}/statements`);
    expect(req.request.params.get('date')).toBe('2026-12-20');
    const line = { time: '2026-12-20T10:00:00Z', reference: 'R', maskedPan: '497010******1234', status: 'CAPTUREE' };
    req.flush({
      date: '2026-12-20', capturedMinor: 5000, capturedCount: 1, refundedMinor: 1000, refundedCount: 1, netMinor: 4000,
      lines: [
        { ...line, type: 'PAYMENT', signedMinor: 5000, amountMinor: 5000 },
        { ...line, type: 'REFUND', status: 'REMBOURSEE', signedMinor: -1000, amountMinor: 1000 }
      ]
    });
    expect(got?.lines.map((l) => l.type)).toEqual(['Paiement', 'Remboursement']);
    expect(got?.netMinor).toBe(4000);
  });
});

describe('MerchantContext', () => {
  let http: HttpTestingController;
  let ctx: MerchantContext;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), { provide: MerchantApi, useClass: HttpMerchantApi }]
    });
    http = TestBed.inject(HttpTestingController);
    ctx = TestBed.inject(MerchantContext);
  });

  afterEach(() => http.verify());

  it('loads the merchant once, before the pages use its id', async () => {
    const first = firstValueFrom(ctx.ensureLoaded());
    const second = firstValueFrom(ctx.ensureLoaded());
    http.expectOne(`${GW}/merchants/me`).flush({ id: MERCHANT_ID, name: 'Shop', legalId: 'RC-1', status: 'ACTIVE', createdAt: '' });
    expect(await first).toBeTrue();
    expect(await second).toBeTrue();
    expect(ctx.id()).toBe(MERCHANT_ID);
    await firstValueFrom(ctx.ensureLoaded());
    http.expectNone(`${GW}/merchants/me`);
  });

  it('lets the page open when /me fails, and asks again next time', async () => {
    const first = firstValueFrom(ctx.ensureLoaded());
    http.expectOne(`${GW}/merchants/me`).flush({}, { status: 404, statusText: 'Not Found' });
    expect(await first).toBeTrue();
    expect(ctx.merchant()).toBeNull();
    ctx.ensureLoaded().subscribe();
    http.expectOne(`${GW}/merchants/me`).flush({ id: MERCHANT_ID, name: 'Shop', legalId: 'RC-1', status: 'ACTIVE', createdAt: '' });
    expect(ctx.id()).toBe(MERCHANT_ID);
  });
});
