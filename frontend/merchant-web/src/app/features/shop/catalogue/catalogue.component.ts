import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MadPipe } from '../../../core/format';
import { Product } from '../../../core/models/payment.model';
import { CartService, DEMO_PRODUCTS } from '../../../core/services/cart.service';
import { ShopHeaderComponent } from '../../../shared/ui/shop-header/shop-header.component';

/** A-01 · Catalogue — /boutique (P1 Hanane). */
@Component({
  selector: 'app-catalogue',
  standalone: true,
  imports: [RouterLink, MadPipe, ShopHeaderComponent],
  templateUrl: './catalogue.component.html',
  styleUrl: './catalogue.component.scss'
})
export class CatalogueComponent {
  private readonly cart = inject(CartService);
  protected readonly categories = ['Tout', 'Audio', 'Informatique', 'Téléphonie', 'Accessoires'];
  protected readonly category = signal('Tout');
  protected readonly query = signal('');
  protected readonly loading = signal(true);
  protected readonly added = signal<Record<string, boolean>>({});
  protected readonly products = computed(() => {
    const q = this.query().trim().toLowerCase();
    return DEMO_PRODUCTS.filter((p) =>
      (this.category() === 'Tout' || p.category === this.category()) && (!q || p.name.toLowerCase().includes(q)));
  });

  constructor() {
    setTimeout(() => this.loading.set(false), 450);
  }

  protected add(p: Product): void {
    this.cart.addProduct(p);
    this.added.update((a) => ({ ...a, [p.id]: true }));
    setTimeout(() => this.added.update((a) => ({ ...a, [p.id]: false })), 1200);
  }
}
