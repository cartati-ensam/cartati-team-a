import { Component, effect, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { CartService } from '../../../core/services/cart.service';

/** Glass header of the demo shop (A-01 to A-04). The cart counter pops when it changes. */
@Component({
  selector: 'app-shop-header',
  standalone: true,
  imports: [RouterLink],
  templateUrl: './shop-header.component.html',
  styleUrl: './shop-header.component.scss'
})
export class ShopHeaderComponent {
  readonly mode = input<'shop' | 'back' | 'steps'>('shop');
  readonly hasSearch = input(false);
  protected readonly cart = inject(CartService);
  protected readonly bump = signal(false);

  constructor() {
    let first = true;
    effect(() => {
      this.cart.itemCount();
      if (first) {
        first = false;
        return;
      }
      this.bump.set(false);
      setTimeout(() => this.bump.set(true));
    }, { allowSignalWrites: true });
  }
}
