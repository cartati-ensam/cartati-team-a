import { Routes } from '@angular/router';

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'shop' },
  {
    path: 'shop',
    loadComponent: () =>
      import('./features/shop/shop.component').then((m) => m.ShopComponent)
  },
  {
    path: 'checkout',
    loadComponent: () =>
      import('./features/checkout/checkout.component').then((m) => m.CheckoutComponent)
  },
  {
    path: 'terminal',
    data: { title: 'Terminal de paiement (P2)' },
    loadComponent: () =>
      import('./features/placeholders/area-placeholder.component').then(
        (m) => m.AreaPlaceholderComponent
      )
  },
  {
    path: 'merchant',
    data: { title: 'Espace commerçant (P2)' },
    loadComponent: () =>
      import('./features/placeholders/area-placeholder.component').then(
        (m) => m.AreaPlaceholderComponent
      )
  },
  { path: '**', redirectTo: 'shop' }
];
