import { Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ModalComponent } from '../../../../shared/components/modal/modal.component';
import { ToastService } from '../../../../shared/components/toast/toast.service';
import { PurchaseService } from '../../../../core/purchase/purchase.service';
import {
  PaymentAccount,
  Purchase,
  PurchaseItem,
  SupplierReturnExcess
} from '../../../../core/purchase/models/purchase.models';
import { isRetryableError, newClientRequestId } from '../../../../shared/utils/client-request-id';

// INV-16: one line of the purchase, with what can still go back to the supplier
export interface ReturnableLine {
  item: PurchaseItem;
  baseQuantity: number;
  available: number;
  // What earlier returns of this line were worth, so the last one takes the rest of its subtotal exactly
  returnedAmount: number;
}

export const RETURN_RETRY_MESSAGE = 'No llegó la respuesta del servidor: la devolución pudo quedar registrada. Vuelve a '
  + 'guardar: si ya se registró, no se duplica.';

/**
 * INV-16: what goes back to the supplier from a delivered purchase, in base units. Its amount (what that part of the
 * lines cost, without shipping) first lowers what is still owed; what was already paid is a credit for the supplier's
 * next purchase or money given back into an account that is not Caja.
 */
@Component({
  selector: 'app-supplier-return-modal',
  standalone: true,
  imports: [CommonModule, FormsModule, ModalComponent],
  templateUrl: './supplier-return-modal.component.html',
  styleUrls: ['./supplier-return-modal.component.css']
})
export class SupplierReturnModalComponent {
  private readonly purchaseService = inject(PurchaseService);
  private readonly toast = inject(ToastService);

  isOpen = input<boolean>(false);
  purchase = input<Purchase | null>(null);
  accounts = input<PaymentAccount[]>([]);

  saved = output<Purchase>();
  close = output<void>();

  // Per purchase line id: what goes back, in base units; empty means nothing
  quantities = signal<Record<string, number | null>>({});
  excess = signal<SupplierReturnExcess | null>(null);
  refundAccountId = signal<string>('');
  comment = signal<string>('');
  error = signal<string | null>(null);
  isSaving = signal<boolean>(false);
  private clientRequestId = newClientRequestId();

  lines = computed<ReturnableLine[]>(() => {
    const purchase = this.purchase();
    if (!purchase) return [];
    const activeReturns = (purchase.returns ?? []).filter(r => r.status === 'ACTIVO');
    return purchase.items.map(item => {
      const baseQuantity = Number(item.baseQuantity ?? item.quantity);
      const returnedAmount = activeReturns.flatMap(r => r.items)
        .filter(i => i.purchaseItemId === item.id)
        .reduce((sum, i) => sum + Number(i.amount), 0);
      return {
        item,
        baseQuantity,
        available: round3(baseQuantity - Number(item.returnedQuantity ?? 0)),
        returnedAmount
      };
    }).filter(line => line.available > 0);
  });

  // D7, FIN-02: the money the supplier gives back never goes into Caja
  refundAccounts = computed(() => this.accounts().filter(a => !a.cashAccount));

  total = computed(() => round2(this.lines().reduce((sum, line) => sum + this.amountOf(line), 0)));
  toBalance = computed(() => round2(Math.min(this.total(), this.purchase()?.balance ?? 0)));
  overBalance = computed(() => round2(this.total() - this.toBalance()));

  constructor() {
    effect(() => {
      if (this.isOpen()) {
        untracked(() => this.reset());
      }
    });
  }

  private reset(): void {
    this.quantities.set({});
    this.excess.set(null);
    this.refundAccountId.set('');
    this.comment.set('');
    this.error.set(null);
    this.isSaving.set(false);
    this.clientRequestId = newClientRequestId();
  }

  isWeighted(line: ReturnableLine): boolean {
    return line.item.saleUnit === 'KILOGRAM';
  }

  quantityOf(line: ReturnableLine): number {
    return Number(this.quantities()[line.item.id]) || 0;
  }

  setQuantity(line: ReturnableLine, value: number | string | null): void {
    const quantity = value === null || value === '' ? null : Number(value);
    this.quantities.update(all => ({ ...all, [line.item.id]: quantity }));
  }

  returnAll(line: ReturnableLine): void {
    this.setQuantity(line, line.available);
  }

  // Its share of the line's subtotal, to the cent, like the server; the last units take what is left of the subtotal
  amountOf(line: ReturnableLine): number {
    const quantity = this.quantityOf(line);
    if (quantity <= 0 || line.baseQuantity <= 0 || line.item.bonus) return 0;
    if (round3(quantity) === line.available) {
      return Math.max(0, round2(line.item.subtotal - line.returnedAmount));
    }
    return round2(line.item.subtotal * quantity / line.baseQuantity);
  }

  submit(): void {
    const purchase = this.purchase();
    if (!purchase) return;
    const chosen = this.lines().filter(line => this.quantityOf(line) > 0);
    if (chosen.length === 0) {
      this.error.set('Escribe cuánto se devuelve de al menos una línea.');
      return;
    }
    const tooMuch = chosen.find(line => this.quantityOf(line) > line.available);
    if (tooMuch) {
      this.error.set(`De '${tooMuch.item.productName}' quedan ${tooMuch.available} por devolver.`);
      return;
    }
    if (this.overBalance() > 0 && !this.excess()) {
      this.error.set('Elige qué pasa con lo que ya estaba pagado: saldo a favor o dinero devuelto.');
      return;
    }
    if (this.overBalance() > 0 && this.excess() === 'REFUND' && !this.refundAccountId()) {
      this.error.set('Elige la cuenta donde entra el dinero devuelto.');
      return;
    }
    const comment = this.comment().trim();
    this.isSaving.set(true);
    this.error.set(null);
    this.purchaseService.registerReturn(purchase.id, {
      clientRequestId: this.clientRequestId,
      lines: chosen.map(line => ({ purchaseItemId: line.item.id, quantity: this.quantityOf(line) })),
      excess: this.overBalance() > 0 ? this.excess() : null,
      refundAccountId: this.overBalance() > 0 && this.excess() === 'REFUND' ? this.refundAccountId() : null,
      comment: comment.length > 0 ? comment : null
    }).subscribe({
      next: updated => {
        const last = updated.returns?.[updated.returns.length - 1];
        this.toast.success(last ? `Devolución ${last.returnNumber} registrada.` : 'Devolución registrada.');
        this.isSaving.set(false);
        this.saved.emit(updated);
      },
      error: err => {
        this.isSaving.set(false);
        this.error.set(isRetryableError(err) ? RETURN_RETRY_MESSAGE : err.error?.message || 'No se pudo registrar la devolución.');
      }
    });
  }

  onClose(): void {
    if (!this.isSaving()) {
      this.close.emit();
    }
  }
}

function round2(value: number): number {
  return Math.round((value + Number.EPSILON) * 100) / 100;
}

function round3(value: number): number {
  return Math.round((value + Number.EPSILON) * 1000) / 1000;
}
