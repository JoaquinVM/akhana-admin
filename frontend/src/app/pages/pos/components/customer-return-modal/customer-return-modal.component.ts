import { Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ModalComponent } from '../../../../shared/components/modal/modal.component';
import { CashLimitWarningComponent } from '../../../../shared/components/cash-limit-warning/cash-limit-warning.component';
import { ProductService } from '../../../../core/product/product.service';
import { Product, isSpecialProduct } from '../../../../core/product/models/product.models';
import { CustomerReturnService } from '../../../../core/customer-return/customer-return.service';
import { CustomerReturn } from '../../../../core/customer-return/models/customer-return.models';
import { searchProducts, stopImplicitSubmit } from '../../../../shared/utils/product-search';
import { isRetryableError, newClientRequestId } from '../../../../shared/utils/client-request-id';

export const CUSTOMER_RETURN_RETRY_MESSAGE = 'No llegó la respuesta del servidor: la devolución pudo quedar registrada. '
  + 'Vuelve a guardar: si ya se registró, no se duplica.';

/**
 * INV-13: a customer return, without looking for the sale (P-09): the product, how much (units, or kilos), the money
 * given back in cash from Caja and whether the product goes back to sale or is waste.
 */
@Component({
  selector: 'app-customer-return-modal',
  standalone: true,
  imports: [CommonModule, FormsModule, ModalComponent, CashLimitWarningComponent],
  templateUrl: './customer-return-modal.component.html',
  styleUrls: ['./customer-return-modal.component.css']
})
export class CustomerReturnModalComponent {
  private readonly productService = inject(ProductService);
  private readonly returnService = inject(CustomerReturnService);

  isOpen = input<boolean>(false);

  saved = output<CustomerReturn>();
  close = output<void>();

  products = signal<Product[]>([]);
  search = signal<string>('');
  product = signal<Product | null>(null);
  quantity = signal<number | null>(1);
  amount = signal<number | null>(null);
  // Typed by hand: stops following quantity × price
  amountTyped = signal<boolean>(false);
  restock = signal<boolean | null>(null);
  comment = signal<string>('');
  error = signal<string | null>(null);
  isSaving = signal<boolean>(false);
  private clientRequestId = newClientRequestId();

  matches = computed(() => {
    const term = this.search().trim();
    return term ? searchProducts(term, this.products()).slice(0, 8) : [];
  });
  isWeighted = computed(() => this.product()?.saleUnit === 'KILOGRAM');
  // A proposal only: what it sells for now; the money given back is what is written
  proposedAmount = computed(() => {
    const product = this.product();
    const quantity = Number(this.quantity()) || 0;
    return product && quantity > 0 ? Math.round(product.sellPrice * quantity * 100) / 100 : null;
  });

  constructor() {
    effect(() => {
      if (this.isOpen()) {
        untracked(() => this.reset());
      }
    });
    // The amount follows the product and the quantity until someone types it
    effect(() => {
      const proposed = this.proposedAmount();
      untracked(() => {
        if (!this.amountTyped()) {
          this.amount.set(proposed);
        }
      });
    });
  }

  private reset(): void {
    this.search.set('');
    this.product.set(null);
    this.quantity.set(1);
    this.amount.set(null);
    this.amountTyped.set(false);
    this.restock.set(null);
    this.comment.set('');
    this.error.set(null);
    this.isSaving.set(false);
    this.clientRequestId = newClientRequestId();
    this.productService.getProducts().subscribe({
      // Special products (free lines, third parties, unidentified) are not returned here
      next: products => this.products.set(products.filter(p => !isSpecialProduct(p) && p.status !== 'ELIMINADO')),
      error: () => this.error.set('No se pudo cargar el catálogo de productos.')
    });
  }

  choose(product: Product): void {
    this.product.set(product);
    this.search.set('');
    this.quantity.set(1);
  }

  onAmountChange(value: number | string | null): void {
    this.amountTyped.set(true);
    this.amount.set(value === null || value === '' ? null : Number(value));
  }

  onEnter(event: Event): void {
    if (!stopImplicitSubmit(event)) {
      return;
    }
    if ((event.target as HTMLElement).hasAttribute('data-return-search') && this.matches().length > 0) {
      this.choose(this.matches()[0]);
    }
  }

  submit(): void {
    const product = this.product();
    if (!product) {
      this.error.set('Elige el producto que se devuelve.');
      return;
    }
    const quantity = Number(this.quantity());
    if (!(quantity > 0)) {
      this.error.set('Escribe la cantidad que se devuelve.');
      return;
    }
    const amount = Number(this.amount());
    if (!(amount > 0)) {
      this.error.set('Escribe el monto que se devuelve.');
      return;
    }
    if (this.restock() === null) {
      this.error.set('Elige si el producto vuelve a la venta o es merma.');
      return;
    }
    const comment = this.comment().trim();
    this.isSaving.set(true);
    this.error.set(null);
    this.returnService.registerReturn({
      clientRequestId: this.clientRequestId,
      productId: product.id,
      quantity,
      amount,
      restock: !!this.restock(),
      comment: comment.length > 0 ? comment : null
    }).subscribe({
      next: ret => {
        this.isSaving.set(false);
        this.saved.emit(ret);
      },
      error: err => {
        this.isSaving.set(false);
        this.error.set(isRetryableError(err) ? CUSTOMER_RETURN_RETRY_MESSAGE
          : err.error?.message || 'No se pudo registrar la devolución.');
      }
    });
  }

  onClose(): void {
    if (!this.isSaving()) {
      this.close.emit();
    }
  }
}
