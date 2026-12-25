/**
 * Production build (Vercel): `ng build` swaps environment.ts for this file (angular.json fileReplacements).
 * Same shape as environment.ts; only the values differ.
 */
export const environment = {
  /** The deployed site always talks to the real backend. */
  useMocks: false,
  /** The public gateway on the VPS (Caddy + HTTPS in front of gateway-service). */
  gatewayBaseUrl: 'https://159-173-84-247.sslip.io',
  /** Demo merchant "Boutique CARTATI" seeded on the server, until MER-01 (GET /api/merchants/me) exists. */
  defaultMerchantId: 'd37e0eed-d510-4386-af13-abc454540f2f',
  /** Demo terminal of that merchant (TPE-03 · démo soutenance). */
  defaultTerminalId: 'ffd0354c-a85c-40d7-9524-cdd92e69ebdd'
};
