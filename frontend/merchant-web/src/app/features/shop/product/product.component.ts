import { Component, computed, inject, input, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { MadPipe } from '../../../core/format';
import { CartService, DEMO_PRODUCTS, MAX_QTY } from '../../../core/services/cart.service';
import { ShopHeaderComponent } from '../../../shared/ui/shop-header/shop-header.component';
import { PaymentFlowService } from '../../terminal/payment-flow.service';

/** A-02 · Fiche produit — /boutique/produit/:id (P1 Hanane). */
@Component({
  selector: 'app-product',
  standalone: true,
  imports: [RouterLink, MadPipe, ShopHeaderComponent],
  templateUrl: './product.component.html',
  styleUrl: './product.component.scss'
})
export class ProductComponent {
  readonly id = input<string>('');
  private readonly cart = inject(CartService);
  private readonly flow = inject(PaymentFlowService);
  private readonly router = inject(Router);
  protected readonly max = MAX_QTY;
  protected readonly qty = signal(1);
  protected readonly added = signal(false);
  protected readonly product = computed(() => DEMO_PRODUCTS.find((p) => p.id === this.id()));

  protected add(): void {
    const p = this.product();
    if (!p) {
      return;
    }
    this.cart.addProduct(p, this.qty());
    this.added.set(true);
    setTimeout(() => this.added.set(false), 1200);
  }

  protected buyNow(): void {
    const p = this.product();
    if (!p) {
      return;
    }
    if (!this.cart.items().some((i) => i.product.id === p.id)) {
      this.cart.addProduct(p, this.qty());
    }
    this.flow.startFromCart();
    void this.router.navigate(['/checkout']);
  }
}
