import { Component, OnInit, computed, inject } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { MadPipe } from '../../core/format';
import { formatAmountMad } from '../../core/models/payment.model';
import { CartService } from '../../core/services/cart.service';
import { ShopHeaderComponent } from '../../shared/ui/shop-header/shop-header.component';
import { PaymentFlowService } from '../terminal/payment-flow.service';

/**
 * A-04 · Récapitulatif — /checkout (P1 Hanane).
 * Creates the transactionId (UUID) here: Team A owns it end to end.
 * The card form, OTP and results that used to live here (CFL-65) moved to the terminal (A-05 to A-09).
 */
@Component({
  selector: 'app-checkout',
  standalone: true,
  imports: [RouterLink, MadPipe, ShopHeaderComponent],
  templateUrl: './checkout.component.html',
  styleUrl: './checkout.component.scss'
})
export class CheckoutComponent implements OnInit {
  protected readonly flow = inject(PaymentFlowService);
  private readonly cart = inject(CartService);
  private readonly router = inject(Router);
  protected readonly options = [
    { key: 'card' as const, title: 'Carte bancaire', desc: "Saisie du numéro, de l'expiration et du CVV sur le terminal", icon: 'M2 5h20v14H2zM2 10h20' },
    { key: 'qr' as const, title: 'Portefeuille mobile (QR)', desc: "Le client présente le QR affiché dans son application bancaire", icon: 'M3 3h7v7H3zM14 3h7v7h-7zM3 14h7v7H3zM14 14h3v3h-3zM18 18h3v3h-3z' }
  ];
  protected readonly cta = computed(() =>
    `Payer ${formatAmountMad(this.flow.amountMinor())} ${this.flow.method() === 'card' ? 'par carte' : 'par QR'}`);

  ngOnInit(): void {
    // Arriving directly on /checkout: build the order from the cart.
    if (!this.flow.fromShop() && this.cart.items().length > 0) {
      this.flow.startFromCart();
    }
  }

  protected go(): void {
    void this.router.navigate([this.flow.method() === 'card' ? '/paiement/carte' : '/paiement/qr']);
  }
}
