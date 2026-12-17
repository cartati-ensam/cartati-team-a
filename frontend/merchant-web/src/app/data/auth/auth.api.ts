import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { ChangePasswordRequest, LoginRequest, LoginResponse, UserProfile } from '../../core/models/auth.model';
import { mockDelay, mockError } from '../mock-delay';

/** user-service (platform, P7 Mouad): authentication. */
export abstract class AuthApi {
  abstract login(request: LoginRequest): Observable<LoginResponse>;
  abstract changePassword(request: ChangePasswordRequest): Observable<void>;
  abstract me(): Observable<UserProfile>;
}

/** Real calls: POST /api/auth/login, POST /api/auth/change-password, GET /api/users/me (all exist). */
@Injectable()
export class HttpAuthApi extends AuthApi {
  private readonly http = inject(HttpClient);
  private readonly base = environment.gatewayBaseUrl;

  login(request: LoginRequest): Observable<LoginResponse> {
    // TODO(MISSING-ENDPOINT: USR-01) the endpoint exists, but role MERCHANT does not: until it does,
    // a real login answers ADMIN/AGENT/CLIENT and the /marchand guard sends the user to /403.
    return this.http.post<LoginResponse>(`${this.base}/api/auth/login`, request);
  }

  changePassword(request: ChangePasswordRequest): Observable<void> {
    return this.http.post<void>(`${this.base}/api/auth/change-password`, request);
  }

  me(): Observable<UserProfile> {
    return this.http.get<UserProfile>(`${this.base}/api/users/me`);
  }
}

/** Demo accounts shown under the login form in mock mode. */
export const MOCK_ACCOUNTS = [
  { phone: '0623456789', password: 'Commercant2026', label: 'Commerçant (Mohamed)', firstLogin: false },
  { phone: '0611111111', password: 'Provisoire1', label: 'Première connexion', firstLogin: true },
  { phone: '0699999999', password: 'peu importe', label: 'Compte bloqué', firstLogin: false }
];

const MERCHANT_USER: UserProfile = {
  id: '9d3c1f0e-5a2b-4c8d-9e7f-1a2b3c4d5e6f',
  phoneNumber: '0623456789',
  firstName: 'Mohamed',
  lastName: 'Youssoufi',
  email: 'mohamed@techstore.ma',
  role: 'MERCHANT',
  status: 'ACTIVE',
  mustChangePassword: false,
  createdAt: '2026-12-11T09:00:00Z'
};

@Injectable()
export class MockAuthApi extends AuthApi {
  private failures = 0;
  private firstLoginDone = false;

  login(request: LoginRequest): Observable<LoginResponse> {
    const phone = request.phoneNumber.replace(/\D/g, '');
    if (phone === '0699999999' || this.failures >= 4) {
      this.failures = 5;
      return mockError(403, 'ACCOUNT_BLOCKED', 'Compte bloqué après 5 tentatives échouées.', 700);
    }
    const account = MOCK_ACCOUNTS.find((a) => a.phone === phone && a.password === request.password);
    if (!account) {
      this.failures++;
      return mockError(401, 'INVALID_CREDENTIALS', 'Téléphone ou mot de passe incorrect.', 700);
    }
    this.failures = 0;
    return mockDelay<LoginResponse>({
      accessToken: 'mock.jwt.token',
      tokenType: 'Bearer',
      expiresIn: 3600,
      userId: MERCHANT_USER.id,
      role: 'MERCHANT',
      passwordChangeRequired: account.firstLogin && !this.firstLoginDone
    }, 700);
  }

  changePassword(): Observable<void> {
    this.firstLoginDone = true;
    return mockDelay<void>(undefined, 600);
  }

  me(): Observable<UserProfile> {
    return mockDelay(MERCHANT_USER);
  }
}
