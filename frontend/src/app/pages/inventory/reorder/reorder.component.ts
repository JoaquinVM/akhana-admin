import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { InventoryService } from '../../../core/inventory/inventory.service';
import { packageEquivalence, stockQuantityText } from '../../../core/inventory/models/inventory.models';
import {
  InventorySettingsRequest, Reorder, ReorderPurchase, ReorderRow, ReorderSupplierGroup, StockMinimum,
  leadText, lineQuantityError, orderText
} from '../../../core/inventory/models/replenishment.models';
import { IconComponent } from '../../../shared/components/icon/icon.component';
import { ModalComponent } from '../../../shared/components/modal/modal.component';
import { ToastService } from '../../../shared/components/toast/toast.service';
import { newClientRequestId } from '../../../shared/utils/client-request-id';
import { MinimumEditorComponent, MinimumTarget } from '../components/minimum-editor/minimum-editor.component';

/** What a row will order: whether it goes in the purchase and how many, in its package, units or kilos. */
interface LineChoice {
  selected: boolean;
  quantity: number | null;
}

/**
 * INV-19 · Para pedir: by supplier, what is under its minimum counting what is on its way, with the quantity rounded up
 * to the package of its last purchase. «Armar pedido» registers the pending purchase with the costs of the system and
 * gives the message for WhatsApp, or to copy without a cell phone. INV-04: the parameters and the minimum by hand.
 */
@Component({
  selector: 'app-reorder',
  standalone: true,
  imports: [CommonModule, FormsModule, IconComponent, ModalComponent, MinimumEditorComponent],
  templateUrl: './reorder.component.html',
  styleUrls: ['../inventory-page.css', './reorder.component.css']
})
export class ReorderComponent implements OnInit {
  private readonly inventoryService = inject(InventoryService);
  private readonly toast = inject(ToastService);

  readonly reorder = signal<Reorder | null>(null);
  readonly isLoading = signal(true);
  readonly errorMessage = signal<string | null>(null);
  readonly choices = signal<Record<string, LineChoice>>({});
  readonly groupErrors = signal<Record<string, string>>({});
  readonly ordering = signal<string | null>(null);
  readonly result = signal<ReorderPurchase | null>(null);
  readonly copied = signal(false);
  readonly copyFailed = signal(false);
  readonly editingMinimum = signal<MinimumTarget | null>(null);

  readonly settingsOpen = signal(false);
  readonly settingsForm = signal<InventorySettingsRequest>({ salesWindowDays: 60, safetyDays: 7, defaultLeadDays: 7, orderCoverDays: 14 });
  readonly settingsError = signal<string | null>(null);
  readonly savingSettings = signal(false);

  // COM-27: one id per supplier's purchase, kept on its retries until it is registered
  private readonly requestIds = new Map<string, string>();

  readonly settings = computed(() => this.reorder()?.settings ?? null);
  readonly groups = computed(() => this.reorder()?.suppliers ?? []);

  readonly leadText = leadText;
  readonly orderText = orderText;

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.isLoading.set(true);
    this.errorMessage.set(null);
    this.inventoryService.getReorder().subscribe({
      next: reorder => {
        this.reorder.set(reorder);
        const choices: Record<string, LineChoice> = {};
        for (const group of reorder.suppliers) {
          for (const row of group.rows) {
            choices[row.productId] = { selected: group.supplierId != null, quantity: this.suggestedLineQuantity(row) };
          }
        }
        this.choices.set(choices);
        this.groupErrors.set({});
        const s = reorder.settings;
        this.settingsForm.set({
          salesWindowDays: s.salesWindowDays, safetyDays: s.safetyDays, defaultLeadDays: s.defaultLeadDays,
          orderCoverDays: s.orderCoverDays
        });
        this.isLoading.set(false);
      },
      error: err => {
        this.isLoading.set(false);
        this.errorMessage.set(err.error?.message || 'No se pudo cargar Para pedir.');
      }
    });
  }

  // In packages when it is bought by package; else in units or kilos
  suggestedLineQuantity(row: ReorderRow): number {
    return row.orderPackage && row.packageQuantity != null ? row.packageQuantity : row.quantity;
  }

  choice(row: ReorderRow): LineChoice {
    return this.choices()[row.productId] ?? { selected: false, quantity: null };
  }

  setSelected(row: ReorderRow, selected: boolean): void {
    this.choices.update(c => ({ ...c, [row.productId]: { ...this.choice(row), selected } }));
  }

  setQuantity(row: ReorderRow, quantity: number | null): void {
    this.choices.update(c => ({ ...c, [row.productId]: { ...this.choice(row), quantity } }));
  }

  lineUnit(row: ReorderRow): string {
    if (row.orderPackage) return row.orderPackage.name;
    return row.saleUnit === 'KILOGRAM' ? 'kg' : 'u';
  }

  lineEstimate(row: ReorderRow): number {
    const quantity = Number(this.choice(row).quantity) || 0;
    return Math.round(quantity * row.unitCost * 100) / 100;
  }

  selectedCount(group: ReorderSupplierGroup): number {
    return group.rows.filter(r => this.choice(r).selected).length;
  }

  selectedTotal(group: ReorderSupplierGroup): number {
    return group.rows.filter(r => this.choice(r).selected).reduce((sum, r) => sum + this.lineEstimate(r), 0);
  }

  qty(quantity: number, row: ReorderRow): string {
    return stockQuantityText(quantity, row.saleUnit);
  }

  equivalence(row: ReorderRow): string | null {
    return packageEquivalence(row.stock, row.saleUnit, row.packages);
  }

  groupKey(group: ReorderSupplierGroup): string {
    return group.supplierId ?? 'none';
  }

  order(group: ReorderSupplierGroup): void {
    if (!group.supplierId) return;
    const supplierId = group.supplierId;
    const selected = group.rows.filter(r => this.choice(r).selected);
    const error = selected.length === 0
      ? 'Elige al menos un producto para pedir.'
      : selected.map(r => lineQuantityError(Number(this.choice(r).quantity), r)).find(e => e != null) ?? null;
    this.groupErrors.update(e => ({ ...e, [supplierId]: error ?? '' }));
    if (error) return;
    let requestId = this.requestIds.get(supplierId);
    if (!requestId) {
      requestId = newClientRequestId();
      this.requestIds.set(supplierId, requestId);
    }
    this.ordering.set(supplierId);
    this.inventoryService.orderFromSupplier({
      supplierId,
      clientRequestId: requestId,
      lines: selected.map(r => ({
        productId: r.productId,
        presentationId: r.orderPackage?.id ?? null,
        quantity: Number(this.choice(r).quantity)
      }))
    }).subscribe({
      next: purchase => {
        this.ordering.set(null);
        this.requestIds.delete(supplierId);
        this.copied.set(false);
        this.copyFailed.set(false);
        this.result.set(purchase);
        this.load();
      },
      error: err => {
        this.ordering.set(null);
        this.groupErrors.update(e => ({ ...e, [supplierId]: err.error?.message || 'No se pudo registrar el pedido.' }));
      }
    });
  }

  copyMessage(): void {
    const message = this.result()?.message;
    if (!message) return;
    // RG-04: the error stays on the screen; the text can still be selected by hand
    if (!navigator.clipboard) {
      this.copyFailed.set(true);
      return;
    }
    navigator.clipboard.writeText(message).then(
      () => this.copied.set(true),
      () => this.copyFailed.set(true)
    );
  }

  // Parameters (INV-04)
  updateSetting(key: keyof InventorySettingsRequest, value: number): void {
    this.settingsForm.update(f => ({ ...f, [key]: value }));
  }

  saveSettings(): void {
    const form = this.settingsForm();
    const values = Object.values(form).map(Number);
    if (values.some(v => !Number.isInteger(v) || v < 0)) {
      this.settingsError.set('Los días deben ser números enteros.');
      return;
    }
    this.savingSettings.set(true);
    this.settingsError.set(null);
    this.inventoryService.updateSettings({
      salesWindowDays: Number(form.salesWindowDays), safetyDays: Number(form.safetyDays),
      defaultLeadDays: Number(form.defaultLeadDays), orderCoverDays: Number(form.orderCoverDays)
    }).subscribe({
      next: () => {
        this.savingSettings.set(false);
        this.settingsOpen.set(false);
        this.toast.success('Parámetros guardados.');
        this.load();
      },
      error: err => {
        this.savingSettings.set(false);
        this.settingsError.set(err.error?.message || 'No se pudieron guardar los parámetros.');
      }
    });
  }

  // Minimum by hand (INV-04)
  editMinimum(row: ReorderRow): void {
    this.editingMinimum.set({
      productId: row.productId, name: row.name, saleUnit: row.saleUnit, minimum: row.minimum,
      suggestedMinimum: row.suggestedMinimum, manualMinimum: row.manualMinimum
    });
  }

  onMinimumSaved(result: StockMinimum): void {
    this.editingMinimum.set(null);
    this.toast.success(result.manualMinimum != null ? 'Mínimo fijado a mano.' : 'Vuelve al mínimo sugerido.');
    this.load();
  }
}
