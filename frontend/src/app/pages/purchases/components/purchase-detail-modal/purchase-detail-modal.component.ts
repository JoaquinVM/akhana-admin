import { Component, computed, effect, inject, input, output, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ModalComponent } from '../../../../shared/components/modal/modal.component';
import { operationDayLabel, storeToday } from '../../../../shared/utils/store-date';
import { CashLimitWarningComponent } from '../../../../shared/components/cash-limit-warning/cash-limit-warning.component';
import { CashClosedNoteComponent } from '../../../../shared/components/cash-closed-note/cash-closed-note.component';
import { VoidReasonModalComponent } from '../void-reason-modal/void-reason-modal.component';
import { PurchasePhotoPanelComponent } from '../purchase-photo-panel/purchase-photo-panel.component';
import { SupplierReturnModalComponent } from '../supplier-return-modal/supplier-return-modal.component';
import { PurchaseService } from '../../../../core/purchase/purchase.service';
import {
  DELIVERY_STATUS_LABELS,
  DELIVERY_TYPE_LABELS,
  DeliveryStatus,
  DeliveryType,
  PAYMENT_STATUS_LABELS,
  PaymentAccount,
  Purchase,
  PurchasePayment,
  PurchasePaymentStatus,
  SupplierReturn,
  paymentSourceFields,
  paymentSourceName
} from '../../../../core/purchase/models/purchase.models';
import { Creditor } from '../../../../core/debt/models/debt.models';
import { formatBs } from '../../../../shared/utils/money';
import { StoreDayPipe } from '../../../../shared/utils/store-day.pipe';
import { ToastService } from '../../../../shared/components/toast/toast.service';

@Component({
  selector: 'app-purchase-detail-modal',
  standalone: true,
  imports: [StoreDayPipe, CommonModule, FormsModule, ModalComponent, VoidReasonModalComponent, CashLimitWarningComponent, CashClosedNoteComponent, PurchasePhotoPanelComponent, SupplierReturnModalComponent],
  templateUrl: './purchase-detail-modal.component.html',
  styleUrls: ['./purchase-detail-modal.component.css']
})
export class PurchaseDetailModalComponent {
  // CAJ-11: «Día 31/10 · cargada el 01/11 00:30» for a payment that counts for another day than the one it was recorded
  readonly dayMark = operationDayLabel;

  private readonly toast = inject(ToastService);
  private readonly purchaseService = inject(PurchaseService);

  purchaseId = input<string | null>(null);
  accounts = input<PaymentAccount[]>([]);
  // Active people who can pay a purchase for the business (DEU-02)
  creditors = input<Creditor[]>([]);
  // COM-25: the arrival can start from a photo while reading is on
  readingAvailable = input<boolean>(false);

  // Emits the updated purchase after a payment, a delivery change or a void, to refresh the list
  updated = output<Purchase>();
  // COM-11: opens the purchase form to edit this purchase
  edit = output<Purchase>();
  // COM-22: the goods arrived; the real costs are registered with a photo or by hand
  arrived = output<{ purchase: Purchase; withPhoto: boolean }>();
  close = output<void>();

  purchase = signal<Purchase | null>(null);
  isLoading = signal<boolean>(false);
  errorMessage = signal<string | null>(null);

  // 'account:<id>' o 'creditor:<id>'
  paymentSource = signal<string>('');
  paymentAmount = signal<number | null>(null);
  paymentNotes = signal<string>('');
  paymentError = signal<string | null>(null);
  isPaying = signal<boolean>(false);

  // COM-07: entrega
  readonly deliveryTypes = Object.entries(DELIVERY_TYPE_LABELS) as [DeliveryType, string][];
  readonly deliveryStatuses = Object.entries(DELIVERY_STATUS_LABELS) as [DeliveryStatus, string][];
  readonly today = todayIso();
  isEditingDelivery = signal<boolean>(false);
  deliveryType = signal<DeliveryType>('EN_TIENDA');
  deliveryStatus = signal<DeliveryStatus>('PENDIENTE');
  deliveryDate = signal<string>('');
  deliveryError = signal<string | null>(null);
  isSavingDelivery = signal<boolean>(false);

  // COM-09: void of the purchase (voidTarget = 'PURCHASE'), of a payment or of a return to the supplier (INV-16)
  voidTarget = signal<'PURCHASE' | PurchasePayment | SupplierReturn | null>(null);
  // INV-16: the form of a return to the supplier
  showReturn = signal<boolean>(false);
  voidError = signal<string | null>(null);
  isVoiding = signal<boolean>(false);

  isActive = computed(() => this.purchase()?.status === 'REGISTRADO');
  // FIN-11: a historical purchase is never edited or voided; it only takes payments
  isEditable = computed(() => this.isActive() && !this.purchase()?.historical);

  // INV-16: only what arrived goes back to the supplier
  canReturn = computed(() => this.isEditable() && this.purchase()?.deliveryStatus === 'ENTREGADO');
  hasActiveReturns = computed(() => (this.purchase()?.returns ?? []).some(r => r.status === 'ACTIVO'));

  canPay = computed(() => {
    const purchase = this.purchase();
    return !!purchase && purchase.status === 'REGISTRADO' && purchase.balance > 0;
  });

  voidTitle = computed(() => {
    const target = this.voidTarget();
    if (!target) {
      return '';
    }
    if (target === 'PURCHASE') {
      return 'Anular pedido ' + this.purchase()?.purchaseNumber;
    }
    return isReturn(target) ? 'Anular devolución ' + target.returnNumber : 'Anular pago';
  });

  voidMessage = computed(() => {
    const target = this.voidTarget();
    if (target === 'PURCHASE') {
      const delivered = this.purchase()?.deliveryStatus === 'ENTREGADO';
      return 'Se anulan todos los pagos y el envío del pedido y cada cuenta recupera su monto. '
        + 'El costo y precio de los productos no cambian.'
        // INV-14: what it put in the stock goes out, even if the stock goes below 0
        + (delivered ? ' Lo que el pedido sumó al stock se resta, aunque alguno quede en negativo.' : '');
    }
    if (target && isReturn(target)) {
      return 'Lo devuelto vuelve al stock.'
        + (target.balanceAmount > 0 ? ` El pedido vuelve a deber ${formatBs(target.balanceAmount)}.` : '')
        + (target.creditAmount > 0 ? ` El saldo a favor de ${formatBs(target.creditAmount)} deja de estar.` : '')
        + (target.refundAmount > 0 ? ` ${target.refundAccountName} devuelve ${formatBs(target.refundAmount)}.` : '');
    }
    if (target) {
      if (target.supplierCredit) {
        return `Se anula el pago de ${formatBs(target.amount)} con saldo a favor: vuelve a quedar a favor para otro pedido.`;
      }
      if (target.creditorName) {
        return `Se anula el pago de ${formatBs(target.amount)} hecho por ${target.creditorName} y baja la deuda con esa persona.`;
      }
      return `Se anula el pago de ${formatBs(target.amount)} desde ${target.accountName} y la cuenta recupera el monto.`;
    }
    return '';
  });

  constructor() {
    effect(() => {
      const id = this.purchaseId();
      if (id) {
        this.load(id);
      } else {
        this.purchase.set(null);
      }
    });
  }

  // A payment made by a person moves no money: the note goes on the account movement
  paysFromAccount = computed(() => this.paymentSource().startsWith('account:'));
  paysFromCash = computed(() => !!this.accounts().find((a) => 'account:' + a.id === this.paymentSource())?.cashAccount);
  // What the note learned from the server; only counts while Caja is chosen
  cashClosed = signal<boolean>(false);

  sourceName(payment: PurchasePayment): string {
    return paymentSourceName(payment);
  }

  statusLabel(status: PurchasePaymentStatus): string {
    return PAYMENT_STATUS_LABELS[status];
  }

  deliveryTypeLabel(type: DeliveryType): string {
    return DELIVERY_TYPE_LABELS[type];
  }

  deliveryStatusLabel(status: DeliveryStatus): string {
    return DELIVERY_STATUS_LABELS[status];
  }

  private load(id: string): void {
    this.isLoading.set(true);
    this.errorMessage.set(null);
    this.paymentError.set(null);
    this.purchaseService.getPurchaseById(id).subscribe({
      next: purchase => {
        this.purchase.set(purchase);
        this.resetPaymentForm(purchase);
        this.isEditingDelivery.set(false);
        this.isLoading.set(false);
      },
      error: err => {
        this.errorMessage.set(err.error?.message || 'No se pudo cargar el pedido.');
        this.isLoading.set(false);
      }
    });
  }

  reload(): void {
    const id = this.purchaseId();
    if (id) {
      this.load(id);
    }
  }

  private resetPaymentForm(purchase: Purchase): void {
    this.paymentSource.set('');
    this.paymentAmount.set(purchase.balance > 0 ? purchase.balance : null);
    this.paymentNotes.set('');
  }

  // COM-03: the cost of one base unit differed from the registered one when buying (COM-29: not the package cost)
  costChanged(item: Purchase['items'][number]): boolean {
    return (item.baseUnitCost ?? item.unitCost) !== item.previousUnitCost;
  }

  registerPayment(): void {
    const purchase = this.purchase();
    if (!purchase) {
      return;
    }
    if (!this.paymentSource()) {
      this.paymentError.set('Elige la cuenta o la persona que pagó.');
      return;
    }
    const amount = Number(this.paymentAmount());
    if (!amount || amount <= 0) {
      this.paymentError.set('Ingresa un monto mayor a 0.');
      return;
    }
    this.isPaying.set(true);
    this.paymentError.set(null);
    const notes = this.paymentNotes().trim();
    this.purchaseService.registerPayment(purchase.id, {
      ...paymentSourceFields(this.paymentSource()),
      amount,
      notes: this.paysFromAccount() && notes.length > 0 ? notes : null
    }).subscribe({
      next: updated => {
        this.toast.success('Pago registrado.');
        this.purchase.set(updated);
        this.resetPaymentForm(updated);
        this.isPaying.set(false);
        this.updated.emit(updated);
      },
      error: err => {
        this.paymentError.set(err.error?.message || 'No se pudo registrar el pago.');
        this.isPaying.set(false);
      }
    });
  }

  startDeliveryEdit(): void {
    const purchase = this.purchase();
    if (!purchase) {
      return;
    }
    this.deliveryType.set(purchase.deliveryType);
    this.deliveryStatus.set(purchase.deliveryStatus);
    this.deliveryDate.set(purchase.deliveryDate ?? '');
    this.deliveryError.set(null);
    this.isEditingDelivery.set(true);
  }

  // INV-14: going back to Pendiente takes out of the stock what the delivery put, even below 0
  backToPending = computed(() => this.purchase()?.deliveryStatus === 'ENTREGADO' && this.deliveryStatus() === 'PENDIENTE');
  // INV-14: marking it Entregado adds its lines to the stock
  nowDelivered = computed(() => this.purchase()?.deliveryStatus === 'PENDIENTE' && this.deliveryStatus() === 'ENTREGADO');

  saveDelivery(): void {
    const purchase = this.purchase();
    if (!purchase) {
      return;
    }
    this.isSavingDelivery.set(true);
    this.deliveryError.set(null);
    this.purchaseService.updateDelivery(purchase.id, {
      deliveryType: this.deliveryType(),
      deliveryStatus: this.deliveryStatus(),
      deliveryDate: this.deliveryDate() || null
    }).subscribe({
      next: updated => {
        this.toast.success('Entrega actualizada.');
        this.purchase.set(updated);
        this.isEditingDelivery.set(false);
        this.isSavingDelivery.set(false);
        this.updated.emit(updated);
      },
      error: err => {
        this.deliveryError.set(err.error?.message || 'No se pudo guardar la entrega.');
        this.isSavingDelivery.set(false);
      }
    });
  }

  // INV-16: «2 u Té verde · 1 kg Nueces»
  returnSummary(ret: SupplierReturn): string {
    return ret.items.map(i => `${i.saleUnit === 'KILOGRAM' ? i.baseQuantity.toFixed(3) + ' kg' : i.baseQuantity + ' u'} ${i.productName}`)
      .join(' · ');
  }

  // INV-16: how the amount was settled
  returnSettlement(ret: SupplierReturn): string {
    const parts: string[] = [];
    if (ret.balanceAmount > 0) parts.push(`${formatBs(ret.balanceAmount)} menos de saldo`);
    if (ret.creditAmount > 0) parts.push(`${formatBs(ret.creditAmount)} a favor`);
    if (ret.refundAmount > 0) parts.push(`${formatBs(ret.refundAmount)} devueltos a ${ret.refundAccountName}`);
    return parts.length > 0 ? parts.join(' · ') : 'Sin monto (bonificación)';
  }

  onReturnSaved(updated: Purchase): void {
    this.showReturn.set(false);
    this.purchase.set(updated);
    this.resetPaymentForm(updated);
    this.updated.emit(updated);
  }

  openVoid(target: 'PURCHASE' | PurchasePayment | SupplierReturn): void {
    this.voidError.set(null);
    this.voidTarget.set(target);
  }

  closeVoid(): void {
    if (!this.isVoiding()) {
      this.voidTarget.set(null);
    }
  }

  confirmVoid(voidReason: string): void {
    const purchase = this.purchase();
    const target = this.voidTarget();
    if (!purchase || !target) {
      return;
    }
    this.isVoiding.set(true);
    this.voidError.set(null);
    const request = target === 'PURCHASE'
      ? this.purchaseService.voidPurchase(purchase.id, { voidReason })
      : isReturn(target)
        ? this.purchaseService.voidReturn(purchase.id, target.id, { voidReason })
        : this.purchaseService.voidPayment(purchase.id, target.id, { voidReason });
    request.subscribe({
      next: updated => {
        this.toast.success(target === 'PURCHASE' ? `Pedido ${updated.purchaseNumber} anulado.`
          : isReturn(target) ? `Devolución ${target.returnNumber} anulada.` : 'Pago anulado.');
        this.purchase.set(updated);
        this.resetPaymentForm(updated);
        this.isVoiding.set(false);
        this.voidTarget.set(null);
        this.updated.emit(updated);
      },
      error: err => {
        this.voidError.set(err.error?.message || 'No se pudo anular.');
        this.isVoiding.set(false);
      }
    });
  }

  onClose(): void {
    if (!this.isPaying() && !this.isVoiding() && !this.isSavingDelivery()) {
      this.close.emit();
    }
  }
}

function todayIso(): string {
  return storeToday();
}

function isReturn(target: PurchasePayment | SupplierReturn): target is SupplierReturn {
  return 'returnNumber' in target;
}
