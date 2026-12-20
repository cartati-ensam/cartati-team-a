import { inject } from '@angular/core';
import { CanActivateFn, Router, Routes } from '@angular/router';
import { firstLoginGuard, roleGuard } from './core/auth/guards';
import { merchantLoadedGuard } from './features/merchant/merchant-context';
import { FlowStep, PaymentFlowService } from './features/terminal/payment-flow.service';

/** A-07/A-08/A-09 only make sense inside a running payment: otherwise back to the card form. */
function flowStepGuard(step: FlowStep): CanActivateFn {
  return () => (inject(PaymentFlowService).step() === step ? true : inject(Router).createUrlTree(['/paiement/carte']));
}

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'boutique' },
  { path: 'shop', redirectTo: 'boutique' },

  // Shop (public) — A-01 to A-04, P1 Hanane
  { path: 'boutique', title: 'Boutique · CARTATI', loadComponent: () => import('./features/shop/catalogue/catalogue.component').then((m) => m.CatalogueComponent) },
  { path: 'boutique/produit/:id', title: 'Produit · CARTATI', loadComponent: () => import('./features/shop/product/product.component').then((m) => m.ProductComponent) },
  { path: 'panier', title: 'Panier · CARTATI', loadComponent: () => import('./features/shop/cart/cart.component').then((m) => m.CartComponent) },
  { path: 'checkout', title: 'Commande · CARTATI', loadComponent: () => import('./features/checkout/checkout.component').then((m) => m.CheckoutComponent) },

  // Payment terminal (public: the shop customer pays here too) — A-05 to A-09, P1 Hanane
  {
    path: 'paiement',
    loadComponent: () => import('./features/terminal/terminal-shell/terminal-shell.component').then((m) => m.TerminalShellComponent),
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'carte' },
      { path: 'carte', title: 'Paiement · CARTATI', data: { mode: 'card' }, loadComponent: () => import('./features/terminal/terminal-form/terminal-form.component').then((m) => m.TerminalFormComponent) },
      { path: 'qr', title: 'Paiement QR · CARTATI', data: { mode: 'qr' }, loadComponent: () => import('./features/terminal/terminal-form/terminal-form.component').then((m) => m.TerminalFormComponent) },
      { path: 'traitement', title: 'Traitement · CARTATI', canActivate: [flowStepGuard('proc')], loadComponent: () => import('./features/terminal/terminal-processing/terminal-processing.component').then((m) => m.TerminalProcessingComponent) },
      { path: 'otp', title: 'Code de confirmation · CARTATI', canActivate: [flowStepGuard('otp')], loadComponent: () => import('./features/terminal/terminal-otp/terminal-otp.component').then((m) => m.TerminalOtpComponent) },
      { path: 'resultat', title: 'Résultat · CARTATI', canActivate: [flowStepGuard('result')], loadComponent: () => import('./features/terminal/terminal-result/terminal-result.component').then((m) => m.TerminalResultComponent) }
    ]
  },

  // Auth — S-01 to S-05
  { path: 'login', title: 'Connexion · CARTATI', loadComponent: () => import('./features/auth/login/login.component').then((m) => m.LoginComponent) },
  { path: 'premiere-connexion', title: 'Première connexion · CARTATI', canActivate: [firstLoginGuard], loadComponent: () => import('./features/auth/first-login/first-login.component').then((m) => m.FirstLoginComponent) },

  // Merchant space — A-10 to A-16, P2 Mohamed (role MERCHANT: MISSING USR-01)
  {
    path: 'marchand',
    canActivate: [roleGuard('MERCHANT')],
    canActivateChild: [merchantLoadedGuard],
    loadComponent: () => import('./shared/ui/merchant-shell/merchant-shell.component').then((m) => m.MerchantShellComponent),
    children: [
      { path: '', pathMatch: 'full', title: 'Tableau de bord · CARTATI', loadComponent: () => import('./features/merchant/dashboard/dashboard.component').then((m) => m.DashboardComponent) },
      { path: 'transactions', title: 'Transactions · CARTATI', loadComponent: () => import('./features/merchant/transactions/transactions.component').then((m) => m.TransactionsComponent) },
      { path: 'transactions/:id', title: 'Transaction · CARTATI', loadComponent: () => import('./features/merchant/transaction-detail/transaction-detail.component').then((m) => m.TransactionDetailComponent) },
      { path: 'releves', title: 'Relevés · CARTATI', loadComponent: () => import('./features/merchant/statements/statements.component').then((m) => m.StatementsComponent) },
      { path: 'profil', title: 'Mon commerce · CARTATI', loadComponent: () => import('./features/merchant/profile/profile.component').then((m) => m.ProfileComponent) }
    ]
  },

  { path: '403', title: 'Accès refusé · CARTATI', data: { kind: '403' }, loadComponent: () => import('./features/auth/error-page/error-page.component').then((m) => m.ErrorPageComponent) },
  { path: '404', title: 'Page introuvable · CARTATI', data: { kind: '404' }, loadComponent: () => import('./features/auth/error-page/error-page.component').then((m) => m.ErrorPageComponent) },
  { path: '**', redirectTo: '404' }
];
