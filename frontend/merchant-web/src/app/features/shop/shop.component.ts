import { Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { formatAmountMad } from '../../core/models/payment.model';
import { CartService, DEMO_PRODUCTS } from '../../core/services/cart.service';

@Component({
  selector: 'app-shop',
  standalone: true,
  imports: [RouterLink],
  template: `
    <div class="shop-layout">
      <section class="catalog">
        <div class="section-header">
          <div>
            <h1>Boutique de démonstration CARTATI</h1>
            <p class="subtitle">Sélectionnez des articles puis passez au paiement par carte en ligne.</p>
          </div>
          <span class="badge">E-Commerce · P1</span>
        </div>

        <div class="product-grid">
          @for (product of products; track product.id) {
            <article class="product-card">
              <span class="category">{{ product.category }}</span>
              <h2>{{ product.name }}</h2>
              <p class="description">{{ product.description }}</p>
              <div class="card-footer">
                <strong class="price">{{ formatMad(product.priceMinor) }}</strong>
                <button type="button" class="btn-primary" (click)="cart.addProduct(product)">
                  Ajouter au panier
                </button>
              </div>
            </article>
          }
        </div>
      </section>

      <aside class="cart-panel">
        <h2>Panier ({{ cart.itemCount() }})</h2>

        @if (cart.items().length === 0) {
          <p class="empty-cart">Votre panier est vide. Ajoutez un article pour tester un paiement.</p>
        } @else {
          <ul class="cart-list">
            @for (item of cart.items(); track item.product.id) {
              <li class="cart-item">
                <div class="item-info">
                  <strong>{{ item.product.name }}</strong>
                  <span>{{ formatMad(item.product.priceMinor) }}</span>
                </div>
                <div class="item-actions">
                  <button
                    type="button"
                    class="btn-qty"
                    aria-label="Diminuer la quantité"
                    (click)="cart.updateQuantity(item.product.id, item.quantity - 1)">
                    −
                  </button>
                  <span class="qty">{{ item.quantity }}</span>
                  <button
                    type="button"
                    class="btn-qty"
                    aria-label="Augmenter la quantité"
                    (click)="cart.updateQuantity(item.product.id, item.quantity + 1)">
                    +
                  </button>
                </div>
              </li>
            }
          </ul>

          <div class="cart-total">
            <span>Total à payer</span>
            <strong>{{ formatMad(cart.totalMinor()) }}</strong>
          </div>

          <a routerLink="/checkout" class="btn-checkout">
            Passer au paiement
          </a>
        }
      </aside>
    </div>
  `,
  styles: [`
    .shop-layout {
      display: grid;
      grid-template-columns: 1fr 340px;
      gap: 1.5rem;
      align-items: start;
    }
    @media (max-width: 900px) {
      .shop-layout { grid-template-columns: 1fr; }
    }
    .section-header {
      display: flex;
      justify-content: space-between;
      align-items: flex-start;
      margin-bottom: 1.25rem;
      gap: 1rem;
    }
    h1 { margin: 0 0 0.25rem; font-size: 1.5rem; color: #0f172a; }
    .subtitle { margin: 0; color: #475569; font-size: 0.95rem; }
    .badge {
      background: #e0f2fe;
      color: #0369a1;
      padding: 0.25rem 0.65rem;
      border-radius: 999px;
      font-size: 0.8rem;
      font-weight: 600;
      white-space: nowrap;
    }
    .product-grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(230px, 1fr));
      gap: 1rem;
    }
    .product-card, .cart-panel {
      background: #fff;
      border: 1px solid #e2e8f0;
      border-radius: 12px;
      padding: 1.25rem;
      box-shadow: 0 1px 2px rgba(15, 23, 42, 0.04);
    }
    .product-card {
      display: flex;
      flex-direction: column;
      gap: 0.5rem;
    }
    .category {
      font-size: 0.75rem;
      text-transform: uppercase;
      letter-spacing: 0.04em;
      color: #64748b;
      font-weight: 600;
    }
    .product-card h2 { margin: 0; font-size: 1.05rem; color: #0f172a; }
    .description { margin: 0; font-size: 0.875rem; color: #475569; flex: 1; }
    .card-footer {
      display: flex;
      justify-content: space-between;
      align-items: center;
      margin-top: 0.75rem;
      gap: 0.5rem;
    }
    .price { font-size: 1.05rem; color: #0f172a; }
    .btn-primary, .btn-checkout {
      background: #0284c7;
      color: #fff;
      border: none;
      border-radius: 8px;
      padding: 0.55rem 0.9rem;
      font-weight: 600;
      cursor: pointer;
      text-decoration: none;
      text-align: center;
      font-size: 0.875rem;
    }
    .btn-primary:hover, .btn-checkout:hover { background: #0369a1; }
    .cart-panel h2 { margin: 0 0 1rem; font-size: 1.15rem; color: #0f172a; }
    .empty-cart { color: #64748b; font-size: 0.9rem; margin: 0; }
    .cart-list { list-style: none; padding: 0; margin: 0 0 1rem; display: flex; flex-direction: column; gap: 0.75rem; }
    .cart-item {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 0.5rem;
      padding-bottom: 0.75rem;
      border-bottom: 1px solid #f1f5f9;
    }
    .item-info { display: flex; flex-direction: column; font-size: 0.875rem; }
    .item-info span { color: #64748b; }
    .item-actions { display: flex; align-items: center; gap: 0.4rem; }
    .btn-qty {
      width: 28px;
      height: 28px;
      border: 1px solid #cbd5e1;
      background: #f8fafc;
      border-radius: 6px;
      cursor: pointer;
      font-weight: 700;
    }
    .qty { min-width: 1.25rem; text-align: center; font-weight: 600; }
    .cart-total {
      display: flex;
      justify-content: space-between;
      align-items: center;
      font-size: 1.05rem;
      margin-bottom: 1rem;
    }
    .btn-checkout { display: block; width: 100%; box-sizing: border-box; padding: 0.75rem; }
  `]
})
export class ShopComponent {
  protected readonly cart = inject(CartService);
  protected readonly products = DEMO_PRODUCTS;
  protected readonly formatMad = formatAmountMad;
}
