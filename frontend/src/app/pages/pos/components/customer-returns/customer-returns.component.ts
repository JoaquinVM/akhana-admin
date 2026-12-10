import { Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ModalComponent } from '../../../../shared/components/modal/modal.component';
import { CustomerReturnService } from '../../../../core/customer-return/customer-return.service';
import { CustomerReturn } from '../../../../core/customer-return/models/customer-return.models';
import { CustomerReturnModalComponent } from '../customer-return-modal/customer-return-modal.component';
import { formatBs } from '../../../../shared/utils/money';

type ListState = 'loading' | 'ready' | 'failed';

/**
 * INV-13: the customer returns of the open session. Registers them (the modal) and voids them with a reason while the
 * session is open (RG-03); after either, the POS reloads the session so the expected cash follows.
 */
@Component({
  selector: 'app-customer-returns',
  standalone: true,
  imports: [CommonModule, FormsModule, ModalComponent, CustomerReturnModalComponent],
  templateUrl: './customer-returns.component.html',
  styleUrls: ['./customer-returns.component.css']
})
export class CustomerReturnsComponent {
  private readonly returnService = inject(CustomerReturnService);

  readonly sessionId = input<string | null>(null);
  readonly canOperate = input<boolean>(false);

  /** Emits the success message after a return or its void. */
  readonly changed = output<string>();

  readonly returns = signal<CustomerReturn[]>([]);
  readonly state = signal<ListState>('loading');
  readonly showForm = signal<boolean>(false);

  readonly voidTarget = signal<CustomerReturn | null>(null);
  readonly voidReason = signal<string>('');
  readonly voidError = signal<string | null>(null);
  readonly isVoiding = signal<boolean>(false);

  readonly activeTotal = computed(() => this.returns().filter(r => r.status === 'ACTIVO')
    .reduce((sum, r) => sum + Number(r.amount), 0));

  constructor() {
    effect(() => {
      const sessionId = this.sessionId();
      untracked(() => this.load(sessionId));
    });
  }

  load(sessionId: string | null = this.sessionId()): void {
    if (!sessionId) {
      this.returns.set([]);
      this.state.set('ready');
      return;
    }
    this.state.set('loading');
    this.returnService.getSessionReturns(sessionId).subscribe({
      next: returns => {
        if (this.sessionId() === sessionId) {
          this.returns.set(returns);
          this.state.set('ready');
        }
      },
      error: () => this.state.set('failed')
    });
  }

  quantityText(ret: CustomerReturn): string {
    return ret.saleUnit === 'KILOGRAM' ? `${Number(ret.quantity).toFixed(3)} kg` : `${Number(ret.quantity)} u`;
  }

  onSaved(ret: CustomerReturn): void {
    this.showForm.set(false);
    this.load();
    this.changed.emit(`Devolución ${ret.returnNumber} registrada: ${formatBs(ret.amount)} salen de Caja.`);
  }

  openVoid(ret: CustomerReturn): void {
    if (ret.status !== 'ACTIVO' || !this.canOperate()) return;
    this.voidTarget.set(ret);
    this.voidReason.set('');
    this.voidError.set(null);
  }

  closeVoid(): void {
    if (!this.isVoiding()) {
      this.voidTarget.set(null);
    }
  }

  confirmVoid(): void {
    const ret = this.voidTarget();
    const reason = this.voidReason().trim();
    if (!ret || this.isVoiding()) return;
    if (!reason) {
      this.voidError.set('El motivo de anulación es obligatorio.');
      return;
    }
    this.isVoiding.set(true);
    this.voidError.set(null);
    this.returnService.voidReturn(ret.id, reason).subscribe({
      next: voided => {
        this.isVoiding.set(false);
        this.voidTarget.set(null);
        this.load();
        this.changed.emit(`Devolución ${voided.returnNumber} anulada: ${formatBs(voided.amount)} vuelven a Caja.`);
      },
      error: err => {
        this.isVoiding.set(false);
        this.voidError.set(err.error?.message || 'No se pudo anular la devolución.');
      }
    });
  }
}
