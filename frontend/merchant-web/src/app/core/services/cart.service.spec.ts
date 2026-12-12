import { TestBed } from '@angular/core/testing';
import { CartService, DEMO_PRODUCTS } from './cart.service';

describe('CartService', () => {
  let service: CartService;

  beforeEach(() => {
    TestBed.configureTestingModule({});
    service = TestBed.inject(CartService);
  });

  it('starts empty with 0 totalMinor', () => {
    expect(service.items().length).toBe(0);
    expect(service.totalMinor()).toBe(0);
    expect(service.itemCount()).toBe(0);
  });

  it('adds products and computes integer cents totalMinor', () => {
    const p1 = DEMO_PRODUCTS[0];
    const p2 = DEMO_PRODUCTS[3];
    service.addProduct(p1);
    service.addProduct(p1);
    service.addProduct(p2);

    expect(service.itemCount()).toBe(3);
    expect(service.totalMinor()).toBe(p1.priceMinor * 2 + p2.priceMinor);
  });

  it('clears the cart', () => {
    service.addProduct(DEMO_PRODUCTS[0]);
    service.clear();
    expect(service.items().length).toBe(0);
    expect(service.totalMinor()).toBe(0);
  });
});
