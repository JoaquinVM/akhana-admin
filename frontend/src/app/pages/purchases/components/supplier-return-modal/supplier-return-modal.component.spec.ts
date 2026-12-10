import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { SupplierReturnModalComponent, RETURN_RETRY_MESSAGE } from './supplier-return-modal.component';
import { PurchaseService } from '../../../../core/purchase/purchase.service';
import { Purchase, PaymentAccount } from '../../../../core/purchase/models/purchase.models';

const accounts: PaymentAccount[] = [
  { id: 'caja', name: 'Caja', color: '#000', cashAccount: true, qrAccount: false },
  { id: 'bisa', name: 'Bisa', color: '#000', cashAccount: false, qrAccount: true }
];

function purchase(overrides: Partial<Purchase> = {}): Purchase {
  return {
    id: 'pur-1', purchaseNumber: 'PED-000001', supplierId: 'sup-1', supplierName: 'Granel', purchaseDate: '2026-12-01',
    status: 'REGISTRADO', itemsTotal: 120, shippingCost: 0, totalAmount: 120, paidAmount: 0, balance: 120,
    paymentStatus: 'POR_PAGAR', consignment: false, comment: null, shippingAccountId: null, shippingAccountName: null,
    deliveryType: 'EN_TIENDA', deliveryStatus: 'ENTREGADO', deliveryDate: '2026-12-01', createdBy: 'ana',
    createdAt: '2026-12-01T10:00:00Z', updatedBy: null, updatedAt: null, voidedBy: null, voidedAt: null, voidReason: null,
    payments: [], revisions: [], returnedAmount: 0, returns: [],
    items: [
      { id: 'it-1', productId: 'p-1', productName: 'Té verde', productCode: 'TE-1', saleUnit: 'UNIT', quantity: 3,
        unitCost: 33.33, subtotal: 99.99, previousUnitCost: 33.33, costUpdated: false, baseQuantity: 3, returnedQuantity: 0 },
      { id: 'it-2', productId: 'p-2', productName: 'Nueces', productCode: 'NUE-1', saleUnit: 'KILOGRAM', quantity: 0.5,
        unitCost: 40, subtotal: 20, previousUnitCost: 40, costUpdated: false, baseQuantity: 0.5, returnedQuantity: 0 }
    ],
    ...overrides
  } as Purchase;
}

describe('SupplierReturnModalComponent (INV-16)', () => {
  let fixture: ComponentFixture<SupplierReturnModalComponent>;
  let component: SupplierReturnModalComponent;
  let purchaseService: any;

  function open(p: Purchase): void {
    fixture.componentRef.setInput('purchase', p);
    fixture.componentRef.setInput('accounts', accounts);
    fixture.componentRef.setInput('isOpen', true);
    fixture.detectChanges();
  }

  beforeEach(async () => {
    purchaseService = {
      registerReturn: vi.fn().mockReturnValue(of(purchase({ returns: [{ returnNumber: 'DVP-000001' } as any] })))
    };
    await TestBed.configureTestingModule({
      imports: [SupplierReturnModalComponent],
      providers: [{ provide: PurchaseService, useValue: purchaseService }]
    }).compileComponents();
    fixture = TestBed.createComponent(SupplierReturnModalComponent);
    component = fixture.componentInstance;
  });

  it('el monto es la parte del subtotal; sin pagar, todo baja el saldo y no pide elegir', () => {
    open(purchase());
    component.setQuantity(component.lines()[0], 1);
    expect(component.amountOf(component.lines()[0])).toBe(33.33);
    expect(component.toBalance()).toBe(33.33);
    expect(component.overBalance()).toBe(0);

    component.submit();
    expect(purchaseService.registerReturn).toHaveBeenCalledWith('pur-1', expect.objectContaining({
      lines: [{ purchaseItemId: 'it-1', quantity: 1 }], excess: null, refundAccountId: null
    }));
  });

  it('lo último que queda de una línea toma el resto de su subtotal, como el servidor', () => {
    open(purchase({
      items: [{ ...purchase().items[0], returnedQuantity: 2 }],
      returns: [{ id: 'r-1', status: 'ACTIVO', items: [
        { purchaseItemId: 'it-1', amount: 33.33 }, { purchaseItemId: 'it-1', amount: 33.33 }] } as any]
    }));
    expect(component.lines()[0].available).toBe(1);
    component.returnAll(component.lines()[0]);
    expect(component.amountOf(component.lines()[0])).toBe(33.33);
  });

  it('pagado, pide saldo a favor o dinero devuelto, y el dinero no puede entrar a Caja', () => {
    open(purchase({ paidAmount: 120, balance: 0, paymentStatus: 'PAGADO' }));
    component.setQuantity(component.lines()[1], 0.25);
    expect(component.overBalance()).toBe(10);

    component.submit();
    expect(component.error()).toContain('saldo a favor o dinero devuelto');
    expect(purchaseService.registerReturn).not.toHaveBeenCalled();

    component.excess.set('REFUND');
    expect(component.refundAccounts().map(a => a.id)).toEqual(['bisa']);
    component.submit();
    expect(component.error()).toBe('Elige la cuenta donde entra el dinero devuelto.');

    component.refundAccountId.set('bisa');
    component.submit();
    expect(purchaseService.registerReturn).toHaveBeenCalledWith('pur-1', expect.objectContaining({
      lines: [{ purchaseItemId: 'it-2', quantity: 0.25 }], excess: 'REFUND', refundAccountId: 'bisa'
    }));
  });

  it('sin cantidades no envía; con la respuesta perdida avisa que puede reintentar con el mismo id', () => {
    open(purchase());
    component.submit();
    expect(component.error()).toBe('Escribe cuánto se devuelve de al menos una línea.');

    purchaseService.registerReturn.mockReturnValue(throwError(() => ({ status: 502 })));
    component.setQuantity(component.lines()[0], 1);
    component.submit();
    expect(component.error()).toBe(RETURN_RETRY_MESSAGE);
    const firstId = purchaseService.registerReturn.mock.calls[0][1].clientRequestId;
    component.submit();
    expect(purchaseService.registerReturn.mock.calls[1][1].clientRequestId).toBe(firstId);
  });

  it('una línea ya devuelta entera no se ofrece', () => {
    open(purchase({ items: [{ ...purchase().items[0], returnedQuantity: 3 }] }));
    expect(component.lines()).toEqual([]);
  });
});
