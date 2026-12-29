import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { CreatePaymentRequest, PaymentResponse } from '../models/payment.model';
import { AcquirerPaymentService } from './acquirer-payment.service';

describe('AcquirerPaymentService', () => {
  let service: AcquirerPaymentService;
  let httpMock: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()]
    });
    service = TestBed.inject(AcquirerPaymentService);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('sends payment request through the gateway (port 8080)', () => {
    const request: CreatePaymentRequest = {
      idempotencyKey: 'idem-123',
      merchantId: '11111111-1111-1111-1111-111111111111',
      amountMinor: 49900,
      currency: 'MAD',
      channel: 'ECOMMERCE',
      pan: '4970100000001234',
      expiry: '09/28',
      cvv: '123'
    };
    const mockResponse: PaymentResponse = {
      transactionId: 'tx-123',
      status: 'AUTORISEE',
      authorizationCode: 'AUTH01',
      maskedPan: '497010******1234',
      amountMinor: 49900,
      currency: 'MAD',
      respondedAt: '2026-12-12T21:00:00Z'
    };

    service.pay(request).subscribe((res) => {
      expect(res.status).toBe('AUTORISEE');
      expect(res.transactionId).toBe('tx-123');
    });

    const req = httpMock.expectOne('http://localhost:8080/api/acquirer/payments');
    expect(req.request.method).toBe('POST');
    expect(req.request.body.amountMinor).toBe(49900);
    req.flush(mockResponse);
  });

  it('polls payment status through the gateway', () => {
    service.getStatus('tx-999').subscribe((res) => {
      expect(res.transactionId).toBe('tx-999');
    });

    const req = httpMock.expectOne('http://localhost:8080/api/acquirer/payments/tx-999');
    expect(req.request.method).toBe('GET');
    req.flush({
      transactionId: 'tx-999',
      status: 'AUTORISEE',
      amountMinor: 10000,
      currency: 'MAD',
      respondedAt: '2026-12-12T21:00:00Z'
    });
  });

  it('captures an authorized payment through the gateway', () => {
    service.capture('tx-555').subscribe((res) => {
      expect(res.status).toBe('CAPTUREE');
    });

    const req = httpMock.expectOne('http://localhost:8080/api/acquirer/payments/tx-555/capture');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toBeNull();
    req.flush({
      transactionId: 'tx-555',
      status: 'CAPTUREE',
      amountMinor: 10000,
      currency: 'MAD',
      respondedAt: '2026-12-12T21:00:00Z'
    });
  });

  it('cancels a payment before capture through the gateway', () => {
    service.cancel('tx-777').subscribe((res) => {
      expect(res.status).toBe('ANNULEE');
    });

    const req = httpMock.expectOne('http://localhost:8080/api/acquirer/payments/tx-777/cancel');
    expect(req.request.method).toBe('POST');
    req.flush({
      transactionId: 'tx-777',
      status: 'ANNULEE',
      amountMinor: 10000,
      currency: 'MAD',
      respondedAt: '2026-12-12T21:00:00Z'
    });
  });
});
