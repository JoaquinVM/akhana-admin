import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { InventoryReportsComponent } from './inventory-reports.component';
import { InventoryService } from '../../../core/inventory/inventory.service';
import { InventoryReport, InventoryReportRow } from '../../../core/inventory/models/inventory-report.models';

describe('InventoryReportsComponent', () => {
  const base: InventoryReportRow = {
    id: 'tea', code: 'NSE-TEA', name: 'Té verde', categoryName: 'Infusiones', supplierName: 'Natuser', saleUnit: 'UNIT',
    productCount: 1, days: 5, stock: 15, stockValue: 150, saleValue: 225, soldQuantity: 5, soldCost: 50,
    averageQuantity: 17, averageValue: 170, rotationUnits: 0.29, rotationValue: 0.29, profit: 25, profitPerBs: 0.15,
    coverageDays: 15
  };
  const group: InventoryReportRow = {
    ...base, id: 'cat', code: null, name: 'Infusiones', categoryName: null, supplierName: null, saleUnit: null,
    days: null, stock: null, soldQuantity: null, averageQuantity: null, rotationUnits: null
  };
  const report: InventoryReport = {
    from: '2026-09-12', to: '2026-12-10', totals: { ...group, id: null, name: 'Total' },
    products: [base, { ...base, id: 'salt', code: 'SAL', name: 'Sal', stockValue: 20, rotationValue: null,
      profitPerBs: null, coverageDays: null, soldQuantity: 0, rotationUnits: null }],
    categories: [group],
    suppliers: [{ ...group, id: 'nat', name: 'Natuser' }]
  };

  let fixture: ComponentFixture<InventoryReportsComponent>;
  let component: InventoryReportsComponent;
  let inventory: any;

  beforeEach(async () => {
    inventory = { getReport: vi.fn(() => of(report)) };
    await TestBed.configureTestingModule({
      imports: [InventoryReportsComponent],
      providers: [{ provide: InventoryService, useValue: inventory }]
    }).compileComponents();
    fixture = TestBed.createComponent(InventoryReportsComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('INV-21: por defecto los últimos 90 días, con valor, rotación, utilidad por Bs y cobertura', () => {
    expect(inventory.getReport).toHaveBeenCalledWith(null, null);
    expect(component.fromDate()).toBe('2026-09-12');
    const text: string = fixture.nativeElement.textContent;
    expect(text).toContain('Bs 150.00');
    expect(text).toContain('Bs 225.00');
    expect(text).toContain('0.29 en unidades');
    expect(text).toContain('0.15');
    expect(text).toContain('15 días');
    expect(text).toContain('Sin ventas');
    expect(text).toContain('Exportar a Excel');
  });

  it('INV-21: el stock promedio no se redondea a la unidad', () => {
    expect(component.average(1.78, base)).toBe('1.78');
    expect(component.average(0.367, { ...base, saleUnit: 'KILOGRAM' })).toBe('0.367 kg');
    expect(component.average(null, base)).toBe('—');
  });

  it('INV-21: cambia entre producto, categoría y proveedor, y ordena', () => {
    component.view.set('categories');
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('1 producto');
    component.view.set('products');
    component.sortBy.set('rotationValue');
    expect(component.rows().map(r => r.name)).toEqual(['Té verde', 'Sal']);
  });

  it('INV-21: al cambiar las fechas pide el reporte de ese rango', () => {
    component.onFromDate('2026-11-01');
    expect(inventory.getReport).toHaveBeenLastCalledWith('2026-11-01', '2026-12-10');
  });
});
