import { Component, computed, effect, inject, input, output, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { InventoryService } from '../../../../core/inventory/inventory.service';
import { StockMinimum } from '../../../../core/inventory/models/replenishment.models';
import { stockQuantityText } from '../../../../core/inventory/models/inventory.models';
import { SaleUnit } from '../../../../core/product/models/product.models';
import { ModalComponent } from '../../../../shared/components/modal/modal.component';

/** What the editor needs of a product: its minimum in force, the suggested one and whether it was fixed by hand. */
export interface MinimumTarget {
  productId: string;
  name: string;
  saleUnit: SaleUnit;
  minimum: number | null;
  suggestedMinimum: number | null;
  manualMinimum: boolean;
}

/**
 * INV-04: fixes the minimum of a product by hand, or goes back to the suggested one. Existencias and Para pedir both
 * open it (P-33: each screen can do everything in it); the server keeps who and when.
 */
@Component({
  selector: 'app-minimum-editor',
  standalone: true,
  imports: [CommonModule, FormsModule, ModalComponent],
  templateUrl: './minimum-editor.component.html',
  styles: [`.muted { color: var(--text-muted); font-size: 0.85rem; margin: 0 0 1rem; }`]
})
export class MinimumEditorComponent {
  private readonly inventoryService = inject(InventoryService);

  readonly target = input<MinimumTarget | null>(null);
  readonly saved = output<StockMinimum>();
  readonly closed = output<void>();

  readonly value = signal<number | null>(null);
  readonly isSaving = signal(false);
  readonly error = signal<string | null>(null);

  readonly unitLabel = computed(() => this.target()?.saleUnit === 'KILOGRAM' ? 'kg' : 'u');
  readonly suggestedText = computed(() => {
    const target = this.target();
    return target?.suggestedMinimum == null ? '—' : stockQuantityText(target.suggestedMinimum, target.saleUnit);
  });

  constructor() {
    effect(() => {
      const target = this.target();
      this.value.set(target?.manualMinimum ? target.minimum : null);
      this.error.set(null);
    });
  }

  save(): void {
    const target = this.target();
    if (!target) return;
    const raw = this.value();
    const minimum = raw == null || (raw as unknown) === '' ? null : Number(raw);
    if (minimum != null && (!Number.isFinite(minimum) || minimum < 0)) {
      this.error.set('El mínimo no puede ser negativo.');
      return;
    }
    this.submit(target.productId, minimum);
  }

  useSuggested(): void {
    const target = this.target();
    if (target) this.submit(target.productId, null);
  }

  private submit(productId: string, minimum: number | null): void {
    this.isSaving.set(true);
    this.error.set(null);
    this.inventoryService.setMinimum(productId, minimum).subscribe({
      next: result => {
        this.isSaving.set(false);
        this.saved.emit(result);
      },
      error: err => {
        this.isSaving.set(false);
        this.error.set(err.error?.message || 'No se pudo guardar el mínimo.');
      }
    });
  }
}
