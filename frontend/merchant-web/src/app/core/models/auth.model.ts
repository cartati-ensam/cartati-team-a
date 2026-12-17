/**
 * user-service (platform). Roles that exist today: ADMIN, AGENT, CLIENT.
 * MERCHANT is needed by the merchant space and does not exist yet (MISSING-ENDPOINT USR-01).
 */
export type Role = 'ADMIN' | 'AGENT' | 'CLIENT' | 'MERCHANT';

/** POST /api/auth/login body (LoginRequest). */
export interface LoginRequest {
  phoneNumber: string;
  password: string;
}

/** POST /api/auth/login response (LoginResponse). */
export interface LoginResponse {
  accessToken: string;
  tokenType: string;
  expiresIn: number;
  userId: string;
  role: Role;
  passwordChangeRequired: boolean;
}

/** POST /api/auth/change-password body (ChangePasswordRequest). */
export interface ChangePasswordRequest {
  currentPassword: string;
  newPassword: string;
}

/** GET /api/users/me (UserResponse). */
export interface UserProfile {
  id: string;
  phoneNumber: string;
  firstName: string;
  lastName: string;
  email?: string;
  role: Role;
  status: 'ACTIVE' | 'BLOCKED';
  mustChangePassword: boolean;
  createdAt: string;
}

export interface Session {
  token: string;
  userId: string;
  role: Role;
  expiresAt: number;
  passwordChangeRequired: boolean;
}

/** Errors the login screen must tell apart (RFC 7807 "code" from user-service). */
export type LoginError = 'INVALID_CREDENTIALS' | 'ACCOUNT_BLOCKED' | 'UNKNOWN';
