import { TestBed } from '@angular/core/testing';
import { CartService, DEMO_PRODUCTS } from './cart.service';

describe('CartService', () => {
  let service: CartService;

  beforeEach(() => {
    sessionStorage.clear();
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

  /** A new service on the same browser tab: what a page refresh does. */
  function refresh(): CartService {
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({});
    return TestBed.inject(CartService);
  }

  it('survives a page refresh, and stays empty once cleared', () => {
    service.addProduct(DEMO_PRODUCTS[0], 2);
    service.addProduct(DEMO_PRODUCTS[3]);
    const total = service.totalMinor();

    const again = refresh();
    expect(again.itemCount()).toBe(3);
    expect(again.totalMinor()).toBe(total);

    again.clear();
    expect(refresh().items().length).toBe(0);
  });

  it('stores ids and quantities only: a modified storage cannot change a price', () => {
    sessionStorage.setItem('cartati.cart', JSON.stringify([
      { id: DEMO_PRODUCTS[0].id, quantity: 1, priceMinor: 1 }, { id: 'inconnu', quantity: 1 },
      { id: DEMO_PRODUCTS[1].id, quantity: -4 }, { id: DEMO_PRODUCTS[2].id, quantity: 1.5 }, null
    ]));
    expect(refresh().totalMinor()).toBe(DEMO_PRODUCTS[0].priceMinor);

    sessionStorage.setItem('cartati.cart', '{illisible');
    expect(refresh().items().length).toBe(0);
  });

  it('clears the cart', () => {
    service.addProduct(DEMO_PRODUCTS[0]);
    service.clear();
    expect(service.items().length).toBe(0);
    expect(service.totalMinor()).toBe(0);
  });
});
