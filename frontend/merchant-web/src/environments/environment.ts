export const environment = {
  /** All frontend calls go through gateway-service (port 8080), never directly to microservices. */
  gatewayBaseUrl: 'http://localhost:8080',
  defaultMerchantId: '11111111-1111-1111-1111-111111111111'
};
