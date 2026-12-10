import { ComponentFixture, TestBed } from '@angular/core/testing';
import { CycleCountCardComponent } from './cycle-count-card.component';
import { CycleCountPlan } from '../../../../../core/inventory/models/replenishment.models';

describe('CycleCountCardComponent', () => {
  const plan: CycleCountPlan = {
    date: '2026-12-10', dailyQuota: 2, productsA: 3, productsB: 5, productsC: 40, due: 5, pending: 1,
    openCountId: null, openCountNumber: null,
    items: [
      { productId: 'm', code: 'MIEL', name: 'Miel', categoryName: 'Dulces', abcClass: 'A', profit: 300,
        lastCountedAt: '2026-11-01T14:00:00Z', dueDate: '2026-11-15', overdueDays: 25, countedToday: false },
      { productId: 's', code: 'SAL', name: 'Sal', categoryName: null, abcClass: 'C', profit: 0,
        lastCountedAt: '2026-09-01T14:00:00Z', dueDate: '2026-11-30', overdueDays: 10, countedToday: true }
    ],
    accuracy: { days: 90, countedProducts: 20, exactProducts: 18, exactPercent: 90, differenceValue: 12.5 }
  };

  let fixture: ComponentFixture<CycleCountCardComponent>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({ imports: [CycleCountCardComponent] }).compileComponents();
    fixture = TestBed.createComponent(CycleCountCardComponent);
    fixture.componentRef.setInput('plan', plan);
    fixture.detectChanges();
  });

  it('INV-17: muestra lo que toca hoy por ABC, lo contado marcado y lo que espera otro día', () => {
    const text: string = fixture.nativeElement.textContent;
    expect(text).toContain('3 A (cada 2 semanas), 5 B (cada mes) y 40 C (cada trimestre)');
    expect(text).toContain('25 días de atraso');
    expect(text).toContain('Contado hoy');
    expect(text).toContain('1 de 2 contados');
    expect(text).toContain('3 más esperan los próximos días');
    expect(text).toContain('Contar estos (1)');
  });

  it('INV-17: la exactitud de los conteos de 90 días', () => {
    const text: string = fixture.nativeElement.textContent;
    expect(text).toContain('90 %');
    expect(text).toContain('18 de 20 sin diferencia');
    expect(text).toContain('Bs 12.50 en diferencias');
  });

  it('INV-17: con un conteo cíclico abierto, se sigue ese', () => {
    let opened: string | null = null;
    fixture.componentInstance.openCount.subscribe(id => opened = id);
    fixture.componentRef.setInput('plan', { ...plan, openCountId: 'c9', openCountNumber: 9 });
    fixture.detectChanges();
    const button: HTMLButtonElement = fixture.nativeElement.querySelector('.cycle-footer button');
    expect(button.textContent).toContain('Seguir el Conteo #9');
    button.click();
    expect(opened).toBe('c9');
  });
});
