import { Component, inject, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { MadPipe } from '../../../core/format';
import { CartService, MAX_QTY } from '../../../core/services/cart.service';
import { ShopHeaderComponent } from '../../../shared/ui/shop-header/shop-header.component';
import { PaymentFlowService } from '../../terminal/payment-flow.service';

/** A-03 · Panier — /panier (P1 Hanane). */
@Component({
  selector: 'app-cart',
  standalone: true,
  imports: [RouterLink, MadPipe, ShopHeaderComponent],
  templateUrl: './cart.component.html',
  styleUrl: './cart.component.scss'
})
export class CartComponent {
  protected readonly cart = inject(CartService);
  private readonly flow = inject(PaymentFlowService);
  private readonly router = inject(Router);
  protected readonly max = MAX_QTY;
  protected readonly leaving = signal<string | null>(null);

  protected remove(id: string): void {
    this.leaving.set(id);
    setTimeout(() => {
      this.cart.removeProduct(id);
      this.leaving.set(null);
    }, 240);
  }

  protected pay(): void {
    this.flow.startFromCart();
    void this.router.navigate(['/checkout']);
  }
}
