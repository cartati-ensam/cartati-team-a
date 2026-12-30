import { Type } from '@angular/core';
import { TestBed, discardPeriodicTasks, fakeAsync, flush, tick } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { CartService, DEMO_PRODUCTS } from './core/services/cart.service';
import { provideData } from './data/data.providers';
import { ErrorPageComponent } from './features/auth/error-page/error-page.component';
import { FirstLoginComponent } from './features/auth/first-login/first-login.component';
import { LoginComponent } from './features/auth/login/login.component';
import { CheckoutComponent } from './features/checkout/checkout.component';
import { DashboardComponent } from './features/merchant/dashboard/dashboard.component';
import { ProfileComponent } from './features/merchant/profile/profile.component';
import { StatementsComponent } from './features/merchant/statements/statements.component';
import { TransactionDetailComponent } from './features/merchant/transaction-detail/transaction-detail.component';
import { TransactionsComponent } from './features/merchant/transactions/transactions.component';
import { CartComponent } from './features/shop/cart/cart.component';
import { CatalogueComponent } from './features/shop/catalogue/catalogue.component';
import { ProductComponent } from './features/shop/product/product.component';
import { TerminalOtpComponent } from './features/terminal/terminal-otp/terminal-otp.component';
import { TerminalFormComponent } from './features/terminal/terminal-form/terminal-form.component';
import { TerminalProcessingComponent } from './features/terminal/terminal-processing/terminal-processing.component';
import { TerminalShellComponent } from './features/terminal/terminal-shell/terminal-shell.component';
import { MerchantShellComponent } from './shared/ui/merchant-shell/merchant-shell.component';

/** Every routed screen renders with the mock data (useMocks = true) and shows its key content. */
describe('Screens smoke test (mock data)', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideData(true)] });
  });

  function render<T>(type: Type<T>, inputs: Record<string, unknown> = {}): string {
    const fixture = TestBed.createComponent(type);
    Object.entries(inputs).forEach(([k, v]) => fixture.componentRef.setInput(k, v));
    fixture.detectChanges();
    tick(2500);
    fixture.detectChanges();
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    fixture.destroy();
    return text;
  }

  const cases: [string, Type<unknown>, Record<string, unknown>, string[]][] = [
    ['A-01 catalogue', CatalogueComponent, {}, [DEMO_PRODUCTS[0].name]],
    ['A-02 produit', ProductComponent, { id: DEMO_PRODUCTS[1].id }, [DEMO_PRODUCTS[1].name]],
    ['A-03 panier', CartComponent, {}, [DEMO_PRODUCTS[0].name]],
    ['A-04 checkout', CheckoutComponent, {}, ['Moyen de paiement']],
    ['A-05 terminal shell', TerminalShellComponent, {}, ['CARTATI', 'Saisie']],
    ['A-05 saisie carte', TerminalFormComponent, { mode: 'card' }, ['Numéro de carte', 'Remplir avec la carte de test']],
    ['A-06 QR', TerminalFormComponent, { mode: 'qr' }, ['Ou coller le code']],
    ['A-07 traitement', TerminalProcessingComponent, {}, ['Traitement en cours', 'Banque']],
    ['A-08 OTP', TerminalOtpComponent, {}, ['Code de confirmation', 'tentative(s) restante(s)', 'Valider']],
    ['A-10 tableau de bord', DashboardComponent, {}, ['Tableau de bord', 'TechStore', '10 dernières transactions']],
    ['A-11 transactions', TransactionsComponent, {}, ['Transactions', 'transaction(s) au total']],
    ['A-12 détail', TransactionDetailComponent, { id: '8b9a2c1d-4e8b-4a77-9f0c-5d2e3a447b6f' }, ['Historique du statut', 'Remboursable restant', 'TX-8B9A2C1D']],
    ['A-15 relevés', StatementsComponent, {}, ['Net du jour', 'Opérations du jour']],
    ['A-16 mon commerce', ProfileComponent, {}, ['TechStore Casablanca', 'Terminaux', 'TPE-03']],
    ['X-SideMer', MerchantShellComponent, {}, []],
    ['S-01 connexion', LoginComponent, {}, ['Connexion', 'Comptes de démonstration']],
    ['S-02 première connexion', FirstLoginComponent, {}, ['10 caractères minimum']],
    ['S-05 403', ErrorPageComponent, { kind: '403' }, ['Accès refusé']],
    ['S-05 404', ErrorPageComponent, { kind: '404' }, ['Page introuvable']]
  ];

  for (const [name, type, inputs, expected] of cases) {
    it(`renders ${name}`, fakeAsync(() => {
      TestBed.inject(CartService).clear();
      TestBed.inject(CartService).addProduct(DEMO_PRODUCTS[0]);
      const text = render(type, inputs);
      expected.forEach((e) => expect(text).toContain(e));
      flush();
      discardPeriodicTasks();
    }));
  }
});
