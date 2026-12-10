import { ComponentFixture, TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { of, throwError } from 'rxjs';
import { CustomerReturnsComponent } from './customer-returns.component';
import { CustomerReturnService } from '../../../../core/customer-return/customer-return.service';
import { ProductService } from '../../../../core/product/product.service';
import { CashService } from '../../../../core/cash/cash.service';
import { CustomerReturn } from '../../../../core/customer-return/models/customer-return.models';

const ret: CustomerReturn = {
  id: 'r-1', returnNumber: 'DEV-000001', cashSessionId: 's1', operationDate: '2026-12-09', productId: 'p-1',
  productName: 'Té verde', productCode: 'TE-1', saleUnit: 'UNIT', quantity: 2, amount: 30, restock: true, comment: null,
  status: 'ACTIVO', createdBy: 'ana', createdAt: '2026-12-09T15:00:00Z', voidedBy: null, voidedAt: null, voidReason: null
};

describe('CustomerReturnsComponent (INV-13)', () => {
  let fixture: ComponentFixture<CustomerReturnsComponent>;
  let component: CustomerReturnsComponent;
  let returnService: any;

  beforeEach(async () => {
    returnService = {
      getSessionReturns: vi.fn().mockReturnValue(of([ret, { ...ret, id: 'r-2', returnNumber: 'DEV-000002', status: 'ANULADO', amount: 10, restock: false }])),
      voidReturn: vi.fn().mockReturnValue(of({ ...ret, status: 'ANULADO' }))
    };
    await TestBed.configureTestingModule({
      imports: [CustomerReturnsComponent],
      providers: [
        { provide: CustomerReturnService, useValue: returnService },
        { provide: ProductService, useValue: { getProducts: vi.fn().mockReturnValue(of([])) } },
        { provide: CashService, useValue: { currentSession: signal<any>(null), getCurrentSession: vi.fn().mockReturnValue(of(null)) } }
      ]
    }).compileComponents();
    fixture = TestBed.createComponent(CustomerReturnsComponent);
    component = fixture.componentInstance;
    fixture.componentRef.setInput('sessionId', 's1');
    fixture.componentRef.setInput('canOperate', true);
    fixture.detectChanges();
  });

  it('lista las devoluciones de la caja y suma solo las activas', () => {
    expect(returnService.getSessionReturns).toHaveBeenCalledWith('s1');
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('DEV-000001');
    expect(text).toContain('2 u Té verde');
    expect(text).toContain('Vuelve a la venta');
    expect(text).toContain('Merma');
    expect(component.activeTotal()).toBe(30);
  });

  it('anula con motivo, recarga la lista y avisa al POS', () => {
    const changed = vi.fn();
    component.changed.subscribe(changed);
    component.openVoid(ret);
    component.confirmVoid();
    expect(component.voidError()).toBe('El motivo de anulación es obligatorio.');

    component.voidReason.set('Se equivocó');
    component.confirmVoid();
    expect(returnService.voidReturn).toHaveBeenCalledWith('r-1', 'Se equivocó');
    expect(changed).toHaveBeenCalledWith('Devolución DEV-000001 anulada: Bs 30.00 vuelven a Caja.');
    expect(returnService.getSessionReturns).toHaveBeenCalledTimes(2);
  });

  it('con la caja cerrada no deja registrar ni anular', () => {
    fixture.componentRef.setInput('canOperate', false);
    fixture.detectChanges();
    component.openVoid(ret);
    expect(component.voidTarget()).toBeNull();
    const button = (fixture.nativeElement as HTMLElement).querySelector('.returns-header button') as HTMLButtonElement;
    expect(button.disabled).toBe(true);
  });

  it('si no carga, ofrece reintentar', () => {
    returnService.getSessionReturns.mockReturnValue(throwError(() => ({ status: 502 })));
    component.load();
    fixture.detectChanges();
    expect(component.state()).toBe('failed');
  });
});
