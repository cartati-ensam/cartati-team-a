import { Provider } from '@angular/core';
import { environment } from '../../environments/environment';
import { AuthApi, HttpAuthApi, MockAuthApi } from './auth/auth.api';
import { HttpMerchantApi, MerchantApi, MockMerchantApi } from './merchant/merchant.api';
import { HttpPaymentApi, MockPaymentApi, PaymentApi } from './payment/payment.api';

/**
 * One switch for the whole app: environment.useMocks.
 * Screens only inject the abstract classes (AuthApi, PaymentApi, MerchantApi).
 * Payment can be forced to HTTP for a live backend demo while keeping auth/merchant mocked.
 */
export function provideData(useMocks = environment.useMocks): Provider[] {
  const useHttpPayment = (environment as { useHttpPayment?: boolean }).useHttpPayment ?? !useMocks;
  return useMocks
    ? [
        { provide: AuthApi, useClass: MockAuthApi },
        { provide: PaymentApi, useClass: useHttpPayment ? HttpPaymentApi : MockPaymentApi },
        { provide: MerchantApi, useClass: MockMerchantApi }
      ]
    : [
        { provide: AuthApi, useClass: HttpAuthApi },
        { provide: PaymentApi, useClass: HttpPaymentApi },
        { provide: MerchantApi, useClass: HttpMerchantApi }
      ];
}
