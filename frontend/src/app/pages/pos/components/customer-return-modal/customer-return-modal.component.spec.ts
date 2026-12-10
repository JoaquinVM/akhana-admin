import { ComponentFixture, TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { of, throwError } from 'rxjs';
import { CUSTOMER_RETURN_RETRY_MESSAGE, CustomerReturnModalComponent } from './customer-return-modal.component';
import { ProductService } from '../../../../core/product/product.service';
import { CustomerReturnService } from '../../../../core/customer-return/customer-return.service';
import { CashService } from '../../../../core/cash/cash.service';
import { Product } from '../../../../core/product/models/product.models';

const tea = { id: 'p-1', code: 'TE-1', name: 'Té verde', supplierName: 'Granel', categoryName: 'Infusiones', tags: [],
  buyPrice: 10, sellPrice: 15, status: 'ACTIVO', saleUnit: 'UNIT' } as unknown as Product;
const nuts = { ...tea, id: 'p-2', code: 'NUE-1', name: 'Nueces', saleUnit: 'KILOGRAM', sellPrice: 60 } as Product;
const special = { ...tea, id: 'p-3', code: 'LIB', name: 'Línea libre', specialType: 'FREE_LINE' } as unknown as Product;

describe('CustomerReturnModalComponent (INV-13)', () => {
  let fixture: ComponentFixture<CustomerReturnModalComponent>;
  let component: CustomerReturnModalComponent;
  let returnService: any;

  beforeEach(async () => {
    returnService = {
      registerReturn: vi.fn().mockReturnValue(of({ id: 'r-1', returnNumber: 'DEV-000001', amount: 30 }))
    };
    await TestBed.configureTestingModule({
      imports: [CustomerReturnModalComponent],
      providers: [
        { provide: ProductService, useValue: { getProducts: vi.fn().mockReturnValue(of([tea, nuts, special])) } },
        { provide: CustomerReturnService, useValue: returnService },
        { provide: CashService, useValue: { currentSession: signal<any>({ id: 's1', expectedCash: 20 }),
          getCurrentSession: vi.fn().mockReturnValue(of({ id: 's1', expectedCash: 20 })) } }
      ]
    }).compileComponents();
    fixture = TestBed.createComponent(CustomerReturnModalComponent);
    component = fixture.componentInstance;
    fixture.componentRef.setInput('isOpen', true);
    fixture.detectChanges();
  });

  it('no ofrece productos especiales y propone el monto con el precio de venta, editable', () => {
    expect(component.products().map(p => p.id)).toEqual(['p-1', 'p-2']);
    component.choose(tea);
    component.quantity.set(2);
    fixture.detectChanges();
    expect(component.amount()).toBe(30);

    component.onAmountChange(25);
    component.quantity.set(3);
    fixture.detectChanges();
    expect(component.amount()).toBe(25);
  });

  it('exige elegir si vuelve a la venta o es merma, y envía lo elegido', () => {
    component.choose(tea);
    fixture.detectChanges();
    component.submit();
    expect(component.error()).toBe('Elige si el producto vuelve a la venta o es merma.');
    expect(returnService.registerReturn).not.toHaveBeenCalled();

    const saved = vi.fn();
    component.saved.subscribe(saved);
    component.restock.set(false);
    component.comment.set(' vencido ');
    component.submit();
    expect(returnService.registerReturn).toHaveBeenCalledWith(expect.objectContaining({
      productId: 'p-1', quantity: 1, amount: 15, restock: false, comment: 'vencido'
    }));
    expect(saved).toHaveBeenCalled();
  });

  it('por kilo la cantidad son kilos; sin respuesta reintenta con el mismo id', () => {
    component.choose(nuts);
    component.quantity.set(0.25);
    fixture.detectChanges();
    expect(component.isWeighted()).toBe(true);
    expect(component.amount()).toBe(15);

    returnService.registerReturn.mockReturnValue(throwError(() => ({ status: 0 })));
    component.restock.set(true);
    component.submit();
    expect(component.error()).toBe(CUSTOMER_RETURN_RETRY_MESSAGE);
    component.submit();
    const ids = returnService.registerReturn.mock.calls.map((c: any[]) => c[0].clientRequestId);
    expect(ids[0]).toBe(ids[1]);
  });

  it('sin producto ni monto no envía', () => {
    component.submit();
    expect(component.error()).toBe('Elige el producto que se devuelve.');
    component.choose(tea);
    component.onAmountChange(null);
    component.restock.set(true);
    component.submit();
    expect(component.error()).toBe('Escribe el monto que se devuelve.');
  });
});
