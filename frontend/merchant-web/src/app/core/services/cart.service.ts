import { Injectable, computed, signal } from '@angular/core';
import { CartItem, Product } from '../models/payment.model';

/** Demo catalogue (frontend only: the shop is a demo, no product backend is needed). Prices in integer cents. */
export const DEMO_PRODUCTS: Product[] = [
  { id: 'prod-casque', name: 'Casque sans fil Atlas', category: 'Audio', priceMinor: 129900,
    description: "Réduction de bruit active, 30 heures d'autonomie, charge rapide USB-C.",
    icon: 'M4 15v-3a8 8 0 0 1 16 0v3M4 15h3v5H5a1 1 0 0 1-1-1zM20 15h-3v5h2a1 1 0 0 0 1-1z' },
  { id: 'prod-laptop', name: 'Ordinateur portable 14"', category: 'Informatique', priceMinor: 499900,
    description: 'Écran 14 pouces, 16 Go de mémoire, SSD 512 Go, 12 heures d\'autonomie.',
    icon: 'M4 5h16v11H4zM2 19h20' },
  { id: 'prod-phone', name: 'Smartphone Medina X', category: 'Téléphonie', priceMinor: 345000,
    description: 'Écran OLED 6,4 pouces, triple capteur photo, 5G.',
    icon: 'M7 2h10v20H7zM11 18h2' },
  { id: 'prod-montre', name: 'Montre connectée', category: 'Accessoires', priceMinor: 89900,
    description: 'Suivi d\'activité, notifications, 7 jours d\'autonomie.',
    icon: 'M8 6h8v12H8zM9 2h6v4M9 18v4h6v-4M12 10v3l1.5 1' },
  { id: 'prod-clavier', name: 'Clavier mécanique', category: 'Informatique', priceMinor: 64900,
    description: 'Switches tactiles silencieux, rétroéclairage blanc, USB-C.',
    icon: 'M2 7h20v10H2zM6 11h.01M10 11h.01M14 11h.01M18 11h.01M7 14h10' },
  { id: 'prod-enceinte', name: 'Enceinte portable', category: 'Audio', priceMinor: 48900,
    description: 'Son 360°, étanche IP67, 15 heures d\'autonomie.',
    icon: 'M7 3h10v18H7zM12 14a2.5 2.5 0 1 0 0 .01M12 7h.01' },
  { id: 'prod-souris', name: 'Souris sans fil', category: 'Accessoires', priceMinor: 18900,
    description: 'Capteur haute précision, double connexion sans fil.',
    icon: 'M7 9a5 5 0 0 1 10 0v6a5 5 0 0 1-10 0zM12 4v5' },
  { id: 'prod-cable', name: 'Câble USB-C 2 m', category: 'Accessoires', priceMinor: 1250,
    description: 'Charge rapide 100 W et transfert de données.',
    icon: 'M8 3v5M16 3v5M6 8h12v4a6 6 0 0 1-12 0zM12 18v3' }
];

/** Max quantity per cart line (A-02 / A-03 steppers). */
export const MAX_QTY = 10;

/** Only product ids and quantities: names and prices always come from the catalogue. Never any card data. */
const STORAGE_KEY = 'cartati.cart';

/** The cart lives until the payment is accepted: it survives a page refresh (this browser tab only). */
@Injectable({ providedIn: 'root' })
export class CartService {
  private readonly itemsSignal = signal<CartItem[]>(this.restore());

  readonly items = this.itemsSignal.asReadonly();
  readonly itemCount = computed(() =>
    this.itemsSignal().reduce((sum, item) => sum + item.quantity, 0)
  );
  readonly totalMinor = computed(() =>
    this.itemsSignal().reduce((sum, item) => sum + item.product.priceMinor * item.quantity, 0)
  );

  addProduct(product: Product, quantity = 1): void {
    this.change((items) => {
      const existing = items.find((i) => i.product.id === product.id);
      if (existing) {
        return items.map((i) =>
          i.product.id === product.id ? { ...i, quantity: Math.min(MAX_QTY, i.quantity + quantity) } : i
        );
      }
      return [...items, { product, quantity: Math.min(MAX_QTY, quantity) }];
    });
  }

  updateQuantity(productId: string, quantity: number): void {
    if (quantity <= 0) {
      this.removeProduct(productId);
      return;
    }
    this.change((items) =>
      items.map((i) => (i.product.id === productId ? { ...i, quantity } : i))
    );
  }

  removeProduct(productId: string): void {
    this.change((items) => items.filter((i) => i.product.id !== productId));
  }

  clear(): void {
    this.change(() => []);
  }

  private change(update: (items: CartItem[]) => CartItem[]): void {
    this.itemsSignal.update(update);
    try {
      sessionStorage.setItem(STORAGE_KEY,
        JSON.stringify(this.itemsSignal().map((i) => ({ id: i.product.id, quantity: i.quantity }))));
    } catch {
      // Storage refused by the browser: the cart still works, it just does not survive a refresh.
    }
  }

  /** Anything unreadable, unknown or out of range is ignored. */
  private restore(): CartItem[] {
    try {
      const saved: unknown = JSON.parse(sessionStorage.getItem(STORAGE_KEY) ?? '[]');
      if (!Array.isArray(saved)) {
        return [];
      }
      return DEMO_PRODUCTS.flatMap((product) => {
        const quantity: unknown = saved.find((line) => line?.id === product.id)?.quantity;
        return Number.isInteger(quantity) && (quantity as number) >= 1 && (quantity as number) <= MAX_QTY
          ? [{ product, quantity: quantity as number }] : [];
      });
    } catch {
      return [];
    }
  }
}
