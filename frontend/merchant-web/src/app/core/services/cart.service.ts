import { Injectable, computed, signal } from '@angular/core';
import { CartItem, Product } from '../models/payment.model';

export const DEMO_PRODUCTS: Product[] = [
  {
    id: 'prod-casque',
    name: 'Casque Audio Sans Fil',
    description: 'Réduction de bruit active, autonomie 30h, Bluetooth 5.3.',
    category: 'Audio',
    priceMinor: 49900
  },
  {
    id: 'prod-clavier',
    name: 'Clavier Mécanique Compact',
    description: 'Switches tactiles silencieux, rétroéclairage blanc, USB-C.',
    category: 'Périphériques',
    priceMinor: 34900
  },
  {
    id: 'prod-souris',
    name: 'Souris Ergonomique Pro',
    description: 'Capteur haute précision, double connexion sans fil.',
    category: 'Périphériques',
    priceMinor: 19900
  },
  {
    id: 'prod-cable',
    name: 'Câble USB-C Tressé 2m',
    description: 'Charge rapide 100W et transfert de données.',
    category: 'Accessoires',
    priceMinor: 7900
  }
];

@Injectable({ providedIn: 'root' })
export class CartService {
  private readonly itemsSignal = signal<CartItem[]>([]);

  readonly items = this.itemsSignal.asReadonly();
  readonly itemCount = computed(() =>
    this.itemsSignal().reduce((sum, item) => sum + item.quantity, 0)
  );
  readonly totalMinor = computed(() =>
    this.itemsSignal().reduce((sum, item) => sum + item.product.priceMinor * item.quantity, 0)
  );

  addProduct(product: Product): void {
    this.itemsSignal.update((items) => {
      const existing = items.find((i) => i.product.id === product.id);
      if (existing) {
        return items.map((i) =>
          i.product.id === product.id ? { ...i, quantity: i.quantity + 1 } : i
        );
      }
      return [...items, { product, quantity: 1 }];
    });
  }

  updateQuantity(productId: string, quantity: number): void {
    if (quantity <= 0) {
      this.removeProduct(productId);
      return;
    }
    this.itemsSignal.update((items) =>
      items.map((i) => (i.product.id === productId ? { ...i, quantity } : i))
    );
  }

  removeProduct(productId: string): void {
    this.itemsSignal.update((items) => items.filter((i) => i.product.id !== productId));
  }

  clear(): void {
    this.itemsSignal.set([]);
  }
}
