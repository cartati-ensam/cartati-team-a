export const environment = {
  /**
   * true  = every screen runs on realistic mock data (no backend needed, demo mode).
   * false = real calls through the gateway. Endpoints that do not exist yet answer with a
   *         MissingEndpointError (see MISSING-ENDPOINTS.md at the root of the repo).
   */
  useMocks: true,
  /** Use real backend for payment flow even when the rest of the app is in mock mode. */
  useHttpPayment: true,
  /** All frontend calls go through gateway-service (port 8080), never directly to microservices. */
  gatewayBaseUrl: '',
  /** Merchant used by the demo shop and the terminal until MER-01 (GET /api/merchants/me) exists. */
  defaultMerchantId: '11111111-1111-1111-1111-111111111111',
  /** Terminal used by the payment terminal screens (TPE-03 · démo soutenance). */
  defaultTerminalId: '33333333-3333-3333-3333-333333333303'
};
