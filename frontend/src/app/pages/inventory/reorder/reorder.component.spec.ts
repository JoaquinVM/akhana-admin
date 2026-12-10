import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { ReorderComponent } from './reorder.component';
import { InventoryService } from '../../../core/inventory/inventory.service';
import { Reorder } from '../../../core/inventory/models/replenishment.models';

describe('ReorderComponent', () => {
  const reorder: Reorder = {
    settings: { salesWindowDays: 60, safetyDays: 7, defaultLeadDays: 7, orderCoverDays: 14, updatedBy: null, updatedAt: null },
    products: 2,
    suppliers: [
      {
        supplierId: 'nat', supplierName: 'Natuser', phone: '7123-4567', whatsappPhone: '59171234567', leadDays: 3,
        leadMeasured: true, estimatedTotal: 46.5,
        rows: [
          { productId: 'bar', code: 'NSE-BAR', name: 'Barra Chia', saleUnit: 'UNIT', stock: 2, incoming: 0, minimum: 5,
            suggestedMinimum: 5, manualMinimum: false, dailySales: 0.5, quantity: 12,
            orderPackage: { id: 'box', name: 'Caja ×12', baseQuantity: 12 }, packageQuantity: 1, unitCost: 24,
            estimatedSubtotal: 24, packages: [{ name: 'Caja ×12', baseQuantity: 12 }] },
          { productId: 'tea', code: 'NSE-TEA', name: 'Té verde', saleUnit: 'UNIT', stock: 1, incoming: 0, minimum: 4,
            suggestedMinimum: 4, manualMinimum: false, dailySales: 0.3, quantity: 9, orderPackage: null,
            packageQuantity: null, unitCost: 2.5, estimatedSubtotal: 22.5, packages: [] }
        ]
      },
      {
        supplierId: null, supplierName: 'Sin proveedor', phone: null, whatsappPhone: null, leadDays: 7,
        leadMeasured: false, estimatedTotal: 3,
        rows: [
          { productId: 'loose', code: 'X-1', name: 'Suelto', saleUnit: 'UNIT', stock: 0, incoming: 0, minimum: 1,
            suggestedMinimum: 1, manualMinimum: false, dailySales: 0.1, quantity: 2, orderPackage: null,
            packageQuantity: null, unitCost: 1.5, estimatedSubtotal: 3, packages: [] }
        ]
      }
    ]
  };

  let fixture: ComponentFixture<ReorderComponent>;
  let component: ReorderComponent;
  let inventory: any;

  beforeEach(async () => {
    inventory = {
      getReorder: vi.fn(() => of(reorder)),
      orderFromSupplier: vi.fn(() => of({ purchaseId: 'p1', purchaseNumber: 'PED-00042', supplierName: 'Natuser',
        message: 'Hola, te escribo de Akhana.', whatsappUrl: 'https://wa.me/59171234567?text=Hola' })),
      updateSettings: vi.fn(() => of(reorder.settings)),
      setMinimum: vi.fn()
    };
    await TestBed.configureTestingModule({
      imports: [ReorderComponent],
      providers: [{ provide: InventoryService, useValue: inventory }]
    }).compileComponents();
    fixture = TestBed.createComponent(ReorderComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('INV-19: lista por proveedor lo que está bajo el mínimo, con lo sugerido en el empaque de la última compra', () => {
    const text: string = fixture.nativeElement.textContent;
    expect(text).toContain('Natuser');
    expect(text).toContain('Tarda 3 días');
    expect(text).toContain('Sugerido: 1 Caja ×12 (12 u)');
    expect(text).toContain('Sin proveedor');
    expect(component.choice(component.groups()[0].rows[0])).toEqual({ selected: true, quantity: 1 });
    // Without supplier it cannot be ordered from here
    expect(component.choice(component.groups()[1].rows[0]).selected).toBe(false);
  });

  it('INV-19: arma el pedido con lo marcado, en empaques o unidades, y el mismo id en sus reintentos', () => {
    const group = component.groups()[0];
    component.setQuantity(group.rows[1], 10);
    component.order(group);
    const request = inventory.orderFromSupplier.mock.calls[0][0];
    expect(request.supplierId).toBe('nat');
    expect(request.lines).toEqual([
      { productId: 'bar', presentationId: 'box', quantity: 1 },
      { productId: 'tea', presentationId: null, quantity: 10 }
    ]);
    expect(component.result()?.purchaseNumber).toBe('PED-00042');
    fixture.detectChanges();
    expect(document.body.textContent).toContain('Abrir WhatsApp');
  });

  it('INV-19: no arma el pedido con una cantidad que no es entera ni sin productos marcados', () => {
    const group = component.groups()[0];
    component.setQuantity(group.rows[0], 1.5);
    component.order(group);
    expect(inventory.orderFromSupplier).not.toHaveBeenCalled();
    expect(component.groupErrors()['nat']).toBe("La cantidad de 'Barra Chia' debe ser entera.");
    component.setSelected(group.rows[0], false);
    component.setSelected(group.rows[1], false);
    component.order(group);
    expect(component.groupErrors()['nat']).toBe('Elige al menos un producto para pedir.');
  });

  it('INV-04: guarda los parámetros y vuelve a calcular la lista', () => {
    component.updateSetting('orderCoverDays', 21);
    component.saveSettings();
    expect(inventory.updateSettings).toHaveBeenCalledWith({ salesWindowDays: 60, safetyDays: 7, defaultLeadDays: 7, orderCoverDays: 21 });
    expect(inventory.getReorder).toHaveBeenCalledTimes(2);
  });
});
