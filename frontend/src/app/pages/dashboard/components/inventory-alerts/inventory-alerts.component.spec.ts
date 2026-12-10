import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { InventoryAlertsComponent } from './inventory-alerts.component';
import { InventoryService } from '../../../../core/inventory/inventory.service';

describe('InventoryAlertsComponent', () => {
  let fixture: ComponentFixture<InventoryAlertsComponent>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [InventoryAlertsComponent],
      providers: [
        provideRouter([]),
        { provide: InventoryService, useValue: { getAlerts: () => of({ belowMinimum: 3, negativeStock: 1,
          withoutMovement: 4, withoutMovementValue: 1250.5, countsToday: 6, countsPending: 2 }) } }
      ]
    }).compileComponents();
    fixture = TestBed.createComponent(InventoryAlertsComponent);
    fixture.detectChanges();
  });

  it('INV-20: las cuatro alertas, cada una con su pantalla', () => {
    const text: string = fixture.nativeElement.textContent;
    expect(text).toContain('Bajo el mínimo');
    expect(text).toContain('3 productos');
    expect(text).toContain('1 producto');
    expect(text).toContain('Bs 1,250.50 al costo');
    expect(text).toContain('2 de 6 por contar');
    const links = Array.from(fixture.nativeElement.querySelectorAll('a')).map((a: any) => a.getAttribute('href'));
    expect(links).toEqual(['/inventory/reorder', '/inventory/stock?filter=NEGATIVE', '/inventory/reports', '/inventory/counts']);
  });
});
