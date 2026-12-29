import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { CreatePaymentRequest, PaymentResponse } from '../models/payment.model';

@Injectable({ providedIn: 'root' })
export class AcquirerPaymentService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = `${environment.gatewayBaseUrl}/api/acquirer/payments`;

  pay(request: CreatePaymentRequest): Observable<PaymentResponse> {
    return this.http.post<PaymentResponse>(this.baseUrl, request);
  }

  getStatus(transactionId: string): Observable<PaymentResponse> {
    return this.http.get<PaymentResponse>(`${this.baseUrl}/${encodeURIComponent(transactionId)}`);
  }

  /** Capture an authorized payment (AUTORISEE -> CAPTUREE): it then goes into the evening clearing file and can be refunded. */
  capture(transactionId: string): Observable<PaymentResponse> {
    return this.http.post<PaymentResponse>(`${this.baseUrl}/${encodeURIComponent(transactionId)}/capture`, null);
  }

  /** PAY-01: cancel before capture (AUTORISEE -> ANNULEE), the cardholder's hold is released. */
  cancel(transactionId: string): Observable<PaymentResponse> {
    return this.http.post<PaymentResponse>(`${this.baseUrl}/${encodeURIComponent(transactionId)}/cancel`, null);
  }
}
