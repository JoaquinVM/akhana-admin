import { Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ModalComponent } from '../../../../shared/components/modal/modal.component';
import { storeToday } from '../../../../shared/utils/store-date';
import { PurchaseService } from '../../../../core/purchase/purchase.service';
import { ProductService } from '../../../../core/product/product.service';
import { CategoryService } from '../../../../core/category/category.service';
import { Product, SaleUnit, isSpecialProduct, purchaseCost } from '../../../../core/product/models/product.models';
import { Category } from '../../../../core/category/models/category.models';
import { Supplier } from '../../../../core/supplier/models/supplier.models';
import { Creditor } from '../../../../core/debt/models/debt.models';
import {
  DELIVERY_STATUS_LABELS,
  DELIVERY_TYPE_LABELS,
  DeliveryStatus,
  DeliveryType,
  PaymentAccount,
  PendingPurchase,
  PriceSuggestion,
  Purchase,
  PurchaseDraft,
  PurchaseDraftLine,
  PurchaseItemRequest,
  PurchasePaymentRequest,
  PurchaseRequest,
  PurchaseUpdateRequest,
  paymentSourceFields
} from '../../../../core/purchase/models/purchase.models';
import { productForEnter, searchProducts, stopImplicitSubmit } from '../../../../shared/utils/product-search';
import { ToastService } from '../../../../shared/components/toast/toast.service';
import { SearchSelectComponent, SearchSelectOption } from '../../../../shared/components/search-select/search-select.component';
import { IconComponent } from '../../../../shared/components/icon/icon.component';
import { QuantityStepperComponent, WEIGHT_STEP_KG } from '../../../../shared/components/quantity-stepper/quantity-stepper.component';
import { CashLimitWarningComponent } from '../../../../shared/components/cash-limit-warning/cash-limit-warning.component';
import { CashClosedNoteComponent } from '../../../../shared/components/cash-closed-note/cash-closed-note.component';
import { ReadingLinesPanelComponent } from '../reading-lines-panel/reading-lines-panel.component';
import { ReadingNoticeComponent } from '../reading-notice/reading-notice.component';
import { isRetryableError, newClientRequestId } from '../../../../shared/utils/client-request-id';

// COM-03: which sell price the product takes if its cost is updated
export type PriceChoice = 'SUGGESTED' | 'CURRENT' | 'CUSTOM';

// COM-29: the package of a line, as it was chosen (a kept line may hold one that is no longer active)
export interface LinePackage {
  id: string;
  name: string;
  baseQuantity: number;
}

export interface PurchaseLineDraft {
  product: Product;
  // COM-29: null for a line in base units; with a package, quantity is whole packs and unitCost the cost of one
  presentation?: LinePackage | null;
  quantity: number;
  unitCost: number;
  updateCost: boolean;
  priceChoice: PriceChoice;
  customPrice: number | null;
  suggestion: PriceSuggestion | null;
  // COM-11: the purchase line it edits; absent for a new line
  itemId?: string | null;
  // COM-20: what the reading says about this line, to review it
  fromReading?: boolean;
  draftKey?: string;
  // What the reading says, to compare it with the product in the line
  readText?: string;
  quantityDoubtful?: boolean;
  quantityText?: string | null;
  costMissing?: boolean;
  costNote?: string | null;
  notInInvoice?: boolean;
  // COM-28: a free line, at cost 0, out of the total and the shipping; fixed once the line exists
  bonus?: boolean;
}

// COM-22: the reason the server stores for an arrival
export const ARRIVAL_REASON = 'Llegó la mercadería';
export const PURCHASE_RETRY_MESSAGE = 'No llegó la respuesta del servidor: el pedido pudo quedar registrado. Vuelve a '
  + 'guardar: si ya se registró, no se duplica.';

export interface NewProductDraft {
  code: string;
  name: string;
  categoryId: string;
  saleUnit: SaleUnit;
  buyPrice: number | null;
  sellPrice: number | null;
}


export function round2(value: number): number {
  return Math.round((value + Number.EPSILON) * 100) / 100;
}

// Store day (yyyy-MM-dd) for the purchase date field: the server rejects a date after today in Bolivia
export function todayIso(): string {
  return storeToday();
}

@Component({
  selector: 'app-purchase-form-modal',
  standalone: true,
  imports: [IconComponent, QuantityStepperComponent, SearchSelectComponent, CommonModule, FormsModule, ModalComponent, CashLimitWarningComponent, CashClosedNoteComponent, ReadingLinesPanelComponent, ReadingNoticeComponent],
  templateUrl: './purchase-form-modal.component.html',
  styleUrls: ['./purchase-form-modal.component.css']
})
export class PurchaseFormModalComponent {
  private readonly toast = inject(ToastService);
  private readonly purchaseService = inject(PurchaseService);
  private readonly productService = inject(ProductService);
  private readonly categoryService = inject(CategoryService);

  isOpen = input<boolean>(false);
  suppliers = input<Supplier[]>([]);
  accounts = input<PaymentAccount[]>([]);
  // Active people who can pay the purchase for the business (DEU-02)
  creditors = input<Creditor[]>([]);
  // COM-11: the purchase to edit; null registers a new one
  purchase = input<Purchase | null>(null);
  // COM-20: what a reading proposes; the form opens filled and nothing is registered until its button
  draft = input<PurchaseDraft | null>(null);
  // COM-22: the goods of this purchase arrived: it ends delivered, with its real costs
  arrival = input<boolean>(false);

  saved = output<Purchase>();
  // CA-12: this invoice completes a pending purchase instead of being a new one
  completePending = output<string>();
  close = output<void>();

  supplierId = signal<string>('');
  purchaseDate = signal<string>(todayIso());
  consignment = signal<boolean>(false);
  comment = signal<string>('');
  shippingCost = signal<number>(0);
  // Who paid the shipping (P-24, DEU-02): an account or a person, never both
  shippingAccountId = signal<string>('');
  shippingCreditorId = signal<string>('');
  // The value of the list: the account id, or 'creditor:<id>'
  shippingSource = computed(() => this.shippingCreditorId() ? 'creditor:' + this.shippingCreditorId() : this.shippingAccountId());
  // COM-07: entrega
  readonly deliveryTypes = Object.entries(DELIVERY_TYPE_LABELS) as [DeliveryType, string][];
  readonly deliveryStatuses = Object.entries(DELIVERY_STATUS_LABELS) as [DeliveryStatus, string][];
  deliveryType = signal<DeliveryType>('EN_TIENDA');
  deliveryStatus = signal<DeliveryStatus>('PENDIENTE');
  deliveryDate = signal<string>('');
  // Optional first payment (COM-05, DEU-02): 'account:<id>' or 'creditor:<id>'; empty, no payment
  initialPaymentSource = signal<string>('');
  // COM-19: what was typed in the amount, null if it was emptied; undefined until someone types, and the lines total applies
  initialPaymentAmount = signal<number | null | undefined>(undefined);
  lines = signal<PurchaseLineDraft[]>([]);
  // INV-16: the credit returns left with the supplier of a new purchase; the server takes it as a «Saldo a favor» payment
  supplierCredit = signal<number>(0);
  // COM-28: the product chosen in the search enters as a bonus (a product that is not in the purchase)
  bonusMode = signal<boolean>(false);
  private bonusKeys = 0;
  // COM-11: every edit needs a reason
  reason = signal<string>('');

  products = signal<Product[]>([]);
  productSearch = signal<string>('');
  categories = signal<Category[]>([]);
  showNewProduct = signal<boolean>(false);
  newProduct = signal<NewProductDraft>(this.emptyNewProduct());
  newProductError = signal<string | null>(null);
  isCreatingProduct = signal<boolean>(false);

  formError = signal<string | null>(null);
  isSubmitting = signal<boolean>(false);
  // COM-27: id of the new purchase, sent again on its retries
  private clientRequestId = newClientRequestId();

  // COM-20: lines of the reading without a product yet (CA-03); they block the button
  unresolvedLines = signal<PurchaseDraftLine[]>([]);
  private resolvingLine = signal<PurchaseDraftLine | null>(null);
  // CA-19: the note says it is paid, and nobody has said where the money came from
  paidProposal = signal<boolean>(false);
  private draftKeys = 0;
  // CA-12: an invoice whose supplier was chosen by hand: its pending purchases are offered first, and block the button
  pendingOffer = signal<PendingPurchase[]>([]);
  isCheckingPending = signal<boolean>(false);

  readonly maxDate = todayIso();

  activeSuppliers = computed(() => this.suppliers().filter(s => s.status === 'ACTIVO'));
  // ~100 suppliers: chosen with a search box
  supplierOptions = computed<SearchSelectOption[]>(() =>
    this.activeSuppliers().map(s => ({ value: s.id, label: s.name, hint: s.code })));

  // Every search match: the purchase supplier's products first, then by relevance
  productMatches = computed(() => {
    const supplierId = this.supplierId();
    return searchProducts(this.productSearch(), this.products().filter(p => p.status !== 'ELIMINADO'))
      .sort((a, b) => Number(b.supplierId === supplierId) - Number(a.supplierId === supplierId));
  });

  // COM-13: current sell price by product; an edited line's product starts without one until the catalog loads
  private sellPrices = computed(() => new Map(this.products().map(p => [p.id, p.sellPrice])));

  itemsTotal = computed(() => round2(this.lines().reduce((sum, line) => sum + this.lineSubtotal(line), 0)));
  // INV-16 (D8): what the supplier's credit pays of this new purchase, before any other payment
  creditApplied = computed(() => this.isEdit() ? 0 : round2(Math.min(this.supplierCredit(), this.itemsTotal())));
  // What is left to pay once the credit is taken: the most the first payment can be
  payableTotal = computed(() => round2(this.itemsTotal() - this.creditApplied()));
  totalAmount = computed(() => round2(this.itemsTotal() + (Number(this.shippingCost()) || 0)));
  // COM-19: the amount shown and sent: the typed one or, until someone types, the lines total (shipping is paid apart)
  initialPaymentValue = computed<number | null>(() => {
    const typed = this.initialPaymentAmount();
    if (typed !== undefined) {
      return typed;
    }
    return this.payableTotal() > 0 ? this.payableTotal() : null;
  });
  // The lines total reads 300.00 in the field; a typed amount stays as it was written
  initialPaymentInput = computed<number | string | null>(() => {
    const value = this.initialPaymentValue();
    return this.initialPaymentAmount() === undefined && value !== null ? value.toFixed(2) : value;
  });
  needsShippingAccount = computed(() => (Number(this.shippingCost()) || 0) > 0);

  isEdit = computed(() => this.purchase() !== null);
  // COM-22: a text stays pending and an arrival ends delivered, whatever the form says
  deliveryLocked = computed(() => this.arrival() || (!this.isEdit() && this.draft()?.source === 'TEXT'));
  // CA-18: the difference with the invoice only means something once every line has its cost
  linesComplete = computed(() => this.unresolvedLines().length === 0 && !this.lines().some(line => line.costMissing));
  // COM-12: a different shipping (amount or account) voids its expense and records a new one
  shippingChanged = computed(() => {
    const purchase = this.purchase();
    if (!purchase) {
      return false;
    }
    const shipping = round2(Number(this.shippingCost()) || 0);
    return shipping !== round2(purchase.shippingCost)
      || (shipping > 0 && (this.shippingAccountId() !== (purchase.shippingAccountId ?? '')
        || this.shippingCreditorId() !== (purchase.shippingCreditorId ?? '')));
  });

  // CAJ-03: what leaves Caja with this form
  private isCashAccount(accountId: string | null | undefined): boolean {
    return !!this.accounts().find(a => a.id === accountId)?.cashAccount;
  }
  paysFromCash = computed(() => {
    const source = this.initialPaymentSource();
    return source.startsWith('account:') && this.isCashAccount(source.slice('account:'.length));
  });
  // An edit that leaves the shipping as it was moves no money
  shipsFromCash = computed(() => this.needsShippingAccount() && this.isCashAccount(this.shippingAccountId())
    && (!this.isEdit() || this.shippingChanged()));
  leavesCash = computed(() => this.paysFromCash() || this.shipsFromCash());
  // The server's last answer, from either list's note: the session is the same for both. Only counts while one is on Caja
  cashClosed = signal<boolean>(false);
  blockedByClosedCash = computed(() => this.leavesCash() && this.cashClosed());
  private cashPayment = computed(() => this.paysFromCash() ? Number(this.initialPaymentValue()) || 0 : 0);
  // COM-12 voids the shipping it replaces: if that one was from Caja, only the difference leaves
  private cashShipping = computed(() => {
    if (!this.shipsFromCash()) {
      return 0;
    }
    const purchase = this.purchase();
    const replaced = purchase && this.isCashAccount(purchase.shippingAccountId) ? purchase.shippingCost : 0;
    return Number(this.shippingCost()) - replaced;
  });
  // Null when nothing leaves: with a negative expected cash, 0 would still read as exceeding it
  cashOutflow = computed<number | null>(() => {
    const outflow = round2(this.cashPayment() + this.cashShipping());
    return outflow > 0 ? outflow : null;
  });
  cashPaymentAndShipping = computed(() => this.cashPayment() > 0 && this.cashShipping() > 0);

  constructor() {
    effect(() => {
      if (this.isOpen()) {
        untracked(() => {
          this.reset();
          this.loadProducts();
        });
      }
    });
    // INV-16: a new purchase to a supplier with a credit says how much of it the credit pays
    effect(() => {
      const supplierId = this.supplierId();
      const open = this.isOpen() && !this.isEdit();
      untracked(() => this.loadSupplierCredit(open ? supplierId : ''));
    });
  }

  private loadSupplierCredit(supplierId: string): void {
    this.supplierCredit.set(0);
    if (!supplierId) {
      return;
    }
    this.purchaseService.getSupplierCredit(supplierId).subscribe({
      next: credit => {
        if (this.supplierId() === supplierId) {
          this.supplierCredit.set(Number(credit.credit) || 0);
        }
      },
      // Without it the server still takes the credit; the form only fails to say so
      error: () => this.supplierCredit.set(0)
    });
  }

  private emptyNewProduct(): NewProductDraft {
    return { code: '', name: '', categoryId: '', saleUnit: 'UNIT', buyPrice: null, sellPrice: null };
  }

  private reset(): void {
    this.cashClosed.set(false);
    this.unresolvedLines.set([]);
    this.resolvingLine.set(null);
    this.paidProposal.set(false);
    this.pendingOffer.set([]);
    this.isCheckingPending.set(false);
    const purchase = this.purchase();
    if (purchase) {
      this.fillFrom(purchase);
      if (this.arrival()) {
        // Without a date the server takes today; the expected date may be in the future
        this.deliveryDate.set(purchase.deliveryStatus === 'ENTREGADO' ? purchase.deliveryDate ?? '' : '');
        this.deliveryStatus.set('ENTREGADO');
        this.reason.set(ARRIVAL_REASON);
      }
      return;
    }
    // COM-27: one id per new purchase form, kept on its retries
    this.clientRequestId = newClientRequestId();
    this.supplierId.set('');
    this.purchaseDate.set(todayIso());
    this.consignment.set(false);
    this.comment.set('');
    this.shippingCost.set(0);
    this.shippingAccountId.set('');
    this.shippingCreditorId.set('');
    this.deliveryType.set('EN_TIENDA');
    this.deliveryStatus.set('PENDIENTE');
    this.deliveryDate.set('');
    this.initialPaymentSource.set('');
    this.initialPaymentAmount.set(undefined);
    this.lines.set([]);
    this.bonusMode.set(false);
    this.reason.set('');
    this.productSearch.set('');
    this.showNewProduct.set(false);
    this.newProduct.set(this.emptyNewProduct());
    this.newProductError.set(null);
    this.formError.set(null);
    this.isSubmitting.set(false);
  }

  // COM-11: the form starts with the purchase as it is; its lines take the catalog product once it loads
  private fillFrom(purchase: Purchase): void {
    this.supplierId.set(purchase.supplierId);
    this.purchaseDate.set(purchase.purchaseDate);
    this.consignment.set(purchase.consignment);
    this.comment.set(purchase.comment ?? '');
    this.shippingCost.set(purchase.shippingCost);
    this.shippingAccountId.set(purchase.shippingAccountId ?? '');
    this.shippingCreditorId.set(purchase.shippingCreditorId ?? '');
    this.deliveryType.set(purchase.deliveryType);
    this.deliveryStatus.set(purchase.deliveryStatus);
    this.deliveryDate.set(purchase.deliveryDate ?? '');
    this.initialPaymentSource.set('');
    this.initialPaymentAmount.set(undefined);
    this.lines.set(purchase.items.map(item => ({
      product: {
        id: item.productId,
        code: item.productCode ?? '',
        name: item.productName,
        saleUnit: item.saleUnit,
        // The cost of one base unit, so a line kept as it was raises no cost alert (COM-29)
        buyPrice: item.baseUnitCost ?? item.unitCost,
        sellPrice: 0
      } as Product,
      presentation: item.presentationId && item.presentationName && item.presentationBaseQuantity
        ? { id: item.presentationId, name: item.presentationName, baseQuantity: item.presentationBaseQuantity }
        : null,
      quantity: item.quantity,
      unitCost: item.unitCost,
      updateCost: false,
      priceChoice: 'SUGGESTED',
      customPrice: null,
      suggestion: null,
      itemId: item.id,
      bonus: item.bonus
    })));
    this.bonusMode.set(false);
    this.reason.set('');
    this.productSearch.set('');
    this.showNewProduct.set(false);
    this.newProduct.set(this.emptyNewProduct());
    this.newProductError.set(null);
    this.formError.set(null);
    this.isSubmitting.set(false);
  }

  private loadProducts(): void {
    // COM-13: the modal stays mounted between openings; the last catalog must not pass for the current prices
    this.products.set([]);
    this.productService.getProducts().subscribe({
      // POS-11: special products are not purchased
      next: products => {
        this.products.set(products.filter(p => !isSpecialProduct(p)));
        // Edited lines compare their cost with the current catalog cost (COM-03)
        const byId = new Map(products.map(p => [p.id, p]));
        this.lines.update(lines => lines.map(line => {
          const product = byId.get(line.product.id);
          return product ? { ...line, product } : line;
        }));
        this.applyDraft();
      },
      error: () => this.formError.set('No se pudo cargar el catálogo de productos.')
    });
  }

  // COM-20: runs once the catalog is here, because the lines of the form need its products
  private applyDraft(): void {
    const draft = this.draft();
    if (!draft) {
      return;
    }
    if (!this.isEdit()) {
      this.supplierId.set(draft.supplierId ?? '');
      this.deliveryStatus.set(draft.source === 'TEXT' ? 'PENDIENTE' : 'ENTREGADO');
      this.paidProposal.set(draft.paidNote);
    }
    if (draft.shippingCost !== null) {
      this.shippingCost.set(draft.shippingCost);
      // CA-20: the invoice says how much, not which account paid it
      if (round2(draft.shippingCost) !== round2(this.purchase()?.shippingCost ?? 0)) {
        this.shippingAccountId.set('');
        this.shippingCreditorId.set('');
      }
    }
    const byId = new Map(this.products().map(product => [product.id, product]));
    const unresolved: PurchaseDraftLine[] = [];
    for (const line of draft.lines) {
      const product = line.productId ? byId.get(line.productId) : undefined;
      if (product) {
        this.placeReadLine(line, product);
      } else {
        unresolved.push(line);
      }
    }
    this.unresolvedLines.set(unresolved);
    // CA-09: what the purchase had and the invoice does not may not have arrived: it is pointed out, not removed
    if (this.arrival()) {
      this.lines.update(lines => lines.map(line => line.fromReading ? line : { ...line, notInInvoice: true }));
    }
  }

  private placeReadLine(line: PurchaseDraftLine, product: Product): void {
    const bonus = !!line.bonus;
    const unitCost = bonus ? 0 : line.unitCost ?? (this.draft()?.source === 'TEXT' ? purchaseCost(product) : null);
    const read = {
      quantity: line.quantity,
      unitCost: unitCost ?? 0,
      fromReading: true,
      readText: line.text,
      quantityDoubtful: line.quantityDoubtful,
      quantityText: line.quantityText,
      costMissing: unitCost === null,
      costNote: line.costNote,
      notInInvoice: false,
      bonus
    };
    const lines = this.lines();
    // COM-28: a bonus read only fills a bonus line, and a paid one a paid line
    const unread = lines.findIndex(l => l.product.id === product.id && !l.fromReading && !!l.bonus === bonus);
    if (unread >= 0) {
      this.updateLine(unread, read);
      return;
    }
    const sameCost = lines.findIndex(l => l.product.id === product.id && l.unitCost === read.unitCost && !!l.bonus === bonus);
    if (sameCost >= 0) {
      const current = lines[sameCost];
      this.updateLine(sameCost, {
        quantity: current.quantity + read.quantity,
        quantityDoubtful: current.quantityDoubtful || read.quantityDoubtful
      });
      return;
    }
    this.lines.update(list => [...list, {
      ...read,
      product,
      updateCost: false,
      priceChoice: 'SUGGESTED',
      customPrice: null,
      suggestion: null,
      draftKey: `read-${this.draftKeys++}`
    }]);
  }

  // COM-21: the person chose the supplier or changed it, and this product is another one's
  fromOtherSupplier(line: PurchaseLineDraft): boolean {
    return !!line.fromReading && !!this.supplierId() && !!line.product.supplierId && line.product.supplierId !== this.supplierId();
  }

  // CA-03: the person says which product the line is
  resolveLine(index: number, product: Product): void {
    const line = this.unresolvedLines()[index];
    this.placeReadLine(line, product);
    this.unresolvedLines.update(lines => lines.filter((_, i) => i !== index));
  }

  discardUnresolved(index: number): void {
    this.unresolvedLines.update(lines => lines.filter((_, i) => i !== index));
  }

  createForUnresolved(index: number): void {
    const line = this.unresolvedLines()[index];
    this.openNewProduct();
    if (this.showNewProduct()) {
      this.resolvingLine.set(line);
      this.patchNewProduct({ name: line.text, buyPrice: line.unitCost });
    }
  }

  // CA-12: with the supplier read, the reading already offered its pending purchases; chosen by hand, it is asked here
  onSupplierChange(supplierId: string): void {
    this.supplierId.set(supplierId);
    this.pendingOffer.set([]);
    if (this.isEdit() || this.draft()?.source !== 'PHOTO' || !supplierId) {
      this.isCheckingPending.set(false);
      return;
    }
    this.isCheckingPending.set(true);
    this.purchaseService.getPendingDelivery(supplierId).subscribe({
      next: pending => {
        if (this.supplierId() === supplierId) {
          this.pendingOffer.set(pending);
          this.isCheckingPending.set(false);
        }
      },
      // Nothing to offer is not a reason to stop registering; the list of Pedidos still shows them
      error: () => {
        if (this.supplierId() === supplierId) {
          this.isCheckingPending.set(false);
        }
      }
    });
  }

  declinePending(): void {
    this.pendingOffer.set([]);
  }

  dismissPaidProposal(): void {
    this.paidProposal.set(false);
  }

  isWeighted(product: Product): boolean {
    return product.saleUnit === 'KILOGRAM';
  }

  // COM-19: in whole numbers, so half a cent rounds up as on the server (scale 2 HALF_UP): 0.015 kg × 137.00 is 2.06
  lineSubtotal(line: PurchaseLineDraft): number {
    const thousandths = Math.round((Number(line.quantity) || 0) * 1000);
    const cents = Math.round((Number(line.unitCost) || 0) * 100);
    return Math.floor((thousandths * cents + 500) / 1000) / 100;
  }

  // DEU-02: the list has accounts and people; choosing one leaves the other empty
  onShippingSourceChange(source: string): void {
    const creditor = source.startsWith('creditor:');
    this.shippingCreditorId.set(creditor ? source.slice('creditor:'.length) : '');
    this.shippingAccountId.set(creditor ? '' : source);
  }

  // COM-19: going back to no payment forgets the typed amount; another source keeps it
  onInitialSourceChange(source: string): void {
    this.initialPaymentSource.set(source);
    if (!source) {
      this.initialPaymentAmount.set(undefined);
    }
  }

  // COM-13: reference only; null while the catalog loads or if the product left it (deleted)
  referenceSellPrice(line: PurchaseLineDraft): number | null {
    return this.sellPrices().get(line.product.id) ?? null;
  }

  // COM-29: the cost of one base unit: the line cost, or the package cost over its base quantity, HALF_UP like the server
  baseUnitCost(line: PurchaseLineDraft): number {
    const cost = Number(line.unitCost) || 0;
    if (!line.presentation) return cost;
    // In whole cents and thousandths, so a half cent rounds up exactly: 25,50 / 12 = 2,125 is 2,13
    const cents = Math.round(cost * 100);
    const thousandths = Math.round(line.presentation.baseQuantity * 1000);
    return Math.floor((2 * cents * 1000 + thousandths) / (2 * thousandths)) / 100;
  }

  // COM-29: base units of a line by package (2 cajas ×12 = 24)
  baseQuantity(line: PurchaseLineDraft): number {
    return line.presentation ? Math.round((Number(line.quantity) || 0) * line.presentation.baseQuantity * 1000) / 1000 : line.quantity;
  }

  // COM-29: «Unidad» or «Kilo» and the active packages of the product, plus the one the line already has
  packageOptions(line: PurchaseLineDraft): LinePackage[] {
    const catalog = this.products().find(p => p.id === line.product.id);
    const options: LinePackage[] = (catalog?.presentations ?? [])
      .filter(p => p.active)
      .map(p => ({ id: p.id, name: p.name, baseQuantity: p.baseQuantity }));
    if (line.presentation && !options.some(o => o.id === line.presentation!.id)) {
      options.unshift(line.presentation);
    }
    return options;
  }

  // COM-29: switching keeps the base units and their cost when it can: 24 u at Bs 10 become 2 cajas ×12 at Bs 120
  onPackageChange(index: number, presentationId: string): void {
    const line = this.lines()[index];
    const next = this.packageOptions(line).find(o => o.id === presentationId) ?? null;
    if ((next?.id ?? null) === (line.presentation?.id ?? null)) return;
    const units = this.baseQuantity(line);
    const unitCost = this.baseUnitCost(line);
    const quantity = next ? Math.max(1, Math.floor(units / next.baseQuantity)) : units;
    const cost = next ? round2(unitCost * next.baseQuantity) : unitCost;
    this.updateLine(index, { presentation: next, quantity, unitCost: cost, suggestion: null });
    const updated = this.lines()[index];
    if (updated.updateCost && this.costDiffers(updated)) {
      this.loadSuggestion(index);
    }
  }

  // COM-03: alert when the cost of one base unit differs from the supplier's last price (COM-29, INV-07)
  costDiffers(line: PurchaseLineDraft): boolean {
    // INV-22: a bonus never raises the alert nor changes the last cost
    if (line.bonus) return false;
    return !line.costMissing && round2(this.baseUnitCost(line)) !== round2(purchaseCost(line.product));
  }

  registeredCost(line: PurchaseLineDraft): number {
    return purchaseCost(line.product);
  }

  // INV-07: each line's part of the shipping by its subtotal, to the cent; the largest line takes the rounding, as
  // the server does
  shippingShares = computed<number[]>(() => {
    const lines = this.lines();
    const shipping = Math.round((Number(this.shippingCost()) || 0) * 100);
    // COM-28: a bonus gets no part of the shipping
    const subtotals = lines.map(line => line.bonus ? 0 : Math.round(this.lineSubtotal(line) * 100));
    const total = subtotals.reduce((sum, cents) => sum + cents, 0);
    if (shipping <= 0 || total <= 0) return lines.map(() => 0);
    const shares = subtotals.map(cents => Math.floor((2 * shipping * cents + total) / (2 * total)));
    let largest = 0;
    subtotals.forEach((cents, i) => { if (cents > subtotals[largest]) largest = i; });
    shares[largest] += shipping - shares.reduce((sum, cents) => sum + cents, 0);
    return shares.map(cents => cents / 100);
  });

  // INV-07: the cost of one base unit placed in the store, with its part of the shipping: the product's new last cost
  landedUnitCost(line: PurchaseLineDraft): number {
    const index = this.lines().indexOf(line);
    const share = index >= 0 ? this.shippingShares()[index] ?? 0 : 0;
    const units = Number(this.baseQuantity(line)) || 0;
    if (units <= 0) return this.baseUnitCost(line);
    return Math.round((this.lineSubtotal(line) + share) * 100 / units) / 100;
  }

  // COM-03 with INV-07: new last cost × current price ÷ current cost, rounded up to the boliviano, like the server
  suggestedSellPrice(line: PurchaseLineDraft): number | null {
    const suggestion = line.suggestion;
    if (!suggestion || !(suggestion.currentCost > 0)) return null;
    const value = this.landedUnitCost(line) * suggestion.currentSellPrice / suggestion.currentCost;
    return Math.ceil(Math.round(value * 1e6) / 1e6);
  }

  // Enter never submits the form (only its button does); in the product search it adds the product typed
  onFormEnter(event: Event): void {
    if (!stopImplicitSubmit(event)) {
      return;
    }
    if ((event.target as HTMLElement).hasAttribute('data-product-search')) {
      const product = productForEnter(this.productSearch(), this.products(), this.productMatches());
      if (product) {
        this.addProduct(product);
      }
    }
  }

  addProduct(product: Product): void {
    if (this.bonusMode()) {
      this.addBonusLine(product);
      this.productSearch.set('');
      return;
    }
    const existing = this.lines().findIndex(l => l.product.id === product.id && !l.bonus);
    if (existing >= 0) {
      const line = this.lines()[existing];
      this.updateLine(existing, { quantity: this.isWeighted(product) ? line.quantity : line.quantity + 1 });
    } else {
      this.lines.update(lines => [...lines, {
        product,
        quantity: 1,
        // COM-03, INV-07: the supplier's last price, not the cost with the shipping
        unitCost: purchaseCost(product),
        updateCost: false,
        priceChoice: 'SUGGESTED',
        customPrice: null,
        suggestion: null
      }]);
    }
    this.productSearch.set('');
  }

  // COM-28: one more free unit of this product (12 + 1); its own line, after the paid one, in base units
  addBonusFor(index: number): void {
    this.addBonusLine(this.lines()[index].product, index);
  }

  private addBonusLine(product: Product, after?: number): void {
    const existing = this.lines().findIndex(l => l.product.id === product.id && l.bonus && !l.itemId);
    if (existing >= 0) {
      const line = this.lines()[existing];
      this.updateLine(existing, { quantity: this.isWeightLine(line) ? line.quantity : line.quantity + 1 });
      return;
    }
    const bonus: PurchaseLineDraft = {
      product,
      quantity: 1,
      unitCost: 0,
      updateCost: false,
      priceChoice: 'SUGGESTED',
      customPrice: null,
      suggestion: null,
      bonus: true,
      draftKey: `bonus-${this.bonusKeys++}`
    };
    this.lines.update(lines => after === undefined
      ? [...lines, bonus]
      : [...lines.slice(0, after + 1), bonus, ...lines.slice(after + 1)]);
  }

  removeLine(index: number): void {
    this.lines.update(lines => lines.filter((_, i) => i !== index));
  }

  updateLine(index: number, patch: Partial<PurchaseLineDraft>): void {
    this.lines.update(lines => lines.map((line, i) => (i === index ? { ...line, ...patch } : line)));
  }

  onQuantityChange(index: number, value: number | string): void {
    this.updateLine(index, { quantity: Number(value) || 0, quantityDoubtful: false });
  }

  // COM-14: 1 by unit or 100 g by kilo, as in the POS; whole packs by package (COM-29)
  private quantityStep(line: PurchaseLineDraft): number {
    return this.isWeightLine(line) ? WEIGHT_STEP_KG : 1;
  }

  // A line in kilos: by kilo and without a package
  isWeightLine(line: PurchaseLineDraft): boolean {
    return this.isWeighted(line.product) && !line.presentation;
  }

  private quantityAfterStep(line: PurchaseLineDraft, step: number): number {
    return Math.round(((Number(line.quantity) || 0) + step) * 1000) / 1000;
  }

  // COM-14: the − stops at the minimum; a line is only removed with its X
  canDecrement(line: PurchaseLineDraft): boolean {
    const remaining = this.quantityAfterStep(line, -this.quantityStep(line));
    return this.isWeightLine(line) ? remaining > 0 : remaining >= 1;
  }

  incrementQuantity(index: number): void {
    const line = this.lines()[index];
    this.updateLine(index, { quantity: this.quantityAfterStep(line, this.quantityStep(line)), quantityDoubtful: false });
  }

  decrementQuantity(index: number): void {
    const line = this.lines()[index];
    if (this.canDecrement(line)) {
      this.updateLine(index, { quantity: this.quantityAfterStep(line, -this.quantityStep(line)), quantityDoubtful: false });
    }
  }

  onCostChange(index: number, value: number | string): void {
    if (this.lines()[index].bonus) return;
    // CA-15: a cost the reading could not know is not filled by emptying the field
    const empty = value === null || value === '';
    this.updateLine(index, { unitCost: Number(value) || 0, suggestion: null, costMissing: empty && !!this.lines()[index].fromReading });
    const line = this.lines()[index];
    if (line.updateCost && this.costDiffers(line)) {
      this.loadSuggestion(index);
    }
  }

  onUpdateCostToggle(index: number, checked: boolean): void {
    this.updateLine(index, { updateCost: checked });
    if (checked) {
      this.loadSuggestion(index);
    }
  }

  private loadSuggestion(index: number): void {
    const line = this.lines()[index];
    this.purchaseService.getPriceSuggestion(line.product.id, this.landedUnitCost(line)).subscribe({
      next: suggestion => {
        const current = this.lines()[index];
        if (!current || current.product.id !== suggestion.productId) {
          return;
        }
        this.updateLine(index, {
          suggestion,
          priceChoice: suggestion.suggestedSellPrice === null ? 'CURRENT' : current.priceChoice
        });
      },
      error: err => this.formError.set(err.error?.message || 'No se pudo calcular el precio sugerido.')
    });
  }

  // Sell price sent: null keeps the current one
  chosenSellPrice(line: PurchaseLineDraft): number | null {
    if (line.priceChoice === 'SUGGESTED') {
      return this.suggestedSellPrice(line);
    }
    if (line.priceChoice === 'CUSTOM') {
      return line.customPrice !== null ? round2(Number(line.customPrice)) : null;
    }
    return null;
  }

  // --- New product from a line (COM-03) ---

  openNewProduct(): void {
    if (!this.supplierId()) {
      this.formError.set('Elige primero el proveedor del pedido.');
      return;
    }
    this.formError.set(null);
    this.newProductError.set(null);
    this.newProduct.set({ ...this.emptyNewProduct(), name: this.productSearch().trim() });
    this.showNewProduct.set(true);
    if (this.categories().length === 0) {
      this.categoryService.getCategories().subscribe({
        next: categories => this.categories.set(categories.filter(c => c.status === 'ACTIVO')),
        error: () => this.newProductError.set('No se pudieron cargar las categorías.')
      });
    }
  }

  patchNewProduct(patch: Partial<NewProductDraft>): void {
    this.newProduct.update(draft => ({ ...draft, ...patch }));
  }

  createProduct(): void {
    const draft = this.newProduct();
    // CAT-01: the cost may be 0 (the server warns); the price must be above 0, which the server checks
    if (!draft.code.trim() || !draft.name.trim() || !draft.categoryId || draft.buyPrice === null
        || draft.sellPrice === null) {
      this.newProductError.set('Completa código, nombre, categoría, costo y precio de venta.');
      return;
    }
    this.isCreatingProduct.set(true);
    this.newProductError.set(null);
    this.productService.createProduct({
      code: draft.code.trim(),
      name: draft.name.trim(),
      categoryId: draft.categoryId,
      supplierId: this.supplierId(),
      tagIds: [],
      buyPrice: draft.buyPrice,
      sellPrice: draft.sellPrice,
      saleUnit: draft.saleUnit
    }).subscribe({
      next: product => {
        this.products.update(list => [...list, product]);
        const resolving = this.resolvingLine();
        const unresolvedIndex = resolving ? this.unresolvedLines().indexOf(resolving) : -1;
        if (unresolvedIndex >= 0) {
          this.resolveLine(unresolvedIndex, product);
        } else {
          this.addProduct(product);
        }
        this.resolvingLine.set(null);
        this.showNewProduct.set(false);
        this.isCreatingProduct.set(false);
      },
      error: err => {
        this.newProductError.set(err.error?.message || 'No se pudo crear el producto.');
        this.isCreatingProduct.set(false);
      }
    });
  }

  // --- Guardar ---

  buildRequest(): PurchaseRequest {
    const items: PurchaseItemRequest[] = this.lines().map(line => {
      const updateProductCost = line.updateCost && this.costDiffers(line);
      return {
        productId: line.product.id,
        quantity: Number(line.quantity),
        // Sent as typed: the server rejects more than 2 decimals instead of rounding them away
        unitCost: line.bonus ? 0 : Number(line.unitCost),
        updateProductCost,
        newSellPrice: updateProductCost ? this.chosenSellPrice(line) : null,
        // COM-28: only a bonus line says so; the server takes the others as paid
        ...(line.bonus ? { bonus: true } : {}),
        // COM-11: only the lines of the edited purchase carry their id; COM-29: only the lines by package, theirs
        ...(line.itemId ? { itemId: line.itemId } : {}),
        ...(line.presentation ? { presentationId: line.presentation.id } : {})
      };
    });
    const shipping = round2(Number(this.shippingCost()) || 0);
    const comment = this.comment().trim();
    return {
      supplierId: this.supplierId(),
      purchaseDate: this.purchaseDate() || null,
      items,
      shippingCost: shipping,
      shippingAccountId: shipping > 0 ? this.shippingAccountId() || null : null,
      shippingCreditorId: shipping > 0 ? this.shippingCreditorId() || null : null,
      consignment: this.consignment(),
      comment: comment.length > 0 ? comment : null,
      deliveryType: this.deliveryType(),
      deliveryStatus: this.deliveryStatus(),
      deliveryDate: this.deliveryDate() || null,
      initialPayment: this.buildInitialPayment(),
      ...(this.draft() ? { readingId: this.draft()!.readingId } : {})
    };
  }

  // COM-11: the same purchase without the first payment, with the reason
  buildUpdateRequest(): PurchaseUpdateRequest {
    const { initialPayment: _, ...request } = this.buildRequest();
    return { ...request, reason: this.reason().trim(), ...(this.arrival() ? { arrival: true } : {}) };
  }

  private buildInitialPayment(): PurchasePaymentRequest | null {
    const source = this.initialPaymentSource();
    if (!source) {
      return null;
    }
    return { ...paymentSourceFields(source), amount: round2(Number(this.initialPaymentValue()) || 0), notes: null };
  }

  submit(): void {
    if (!this.supplierId()) {
      this.formError.set('Elige el proveedor del pedido.');
      return;
    }
    if (this.isCheckingPending()) {
      this.formError.set('Revisando los pedidos pendientes del proveedor. Intenta de nuevo.');
      return;
    }
    if (this.pendingOffer().length > 0) {
      this.formError.set('Este proveedor tiene pedidos pendientes: diga si esta factura completa uno.');
      return;
    }
    if (this.unresolvedLines().length > 0) {
      this.formError.set('Elige el producto de las líneas leídas, o quítalas.');
      return;
    }
    const noCost = this.lines().find(line => line.costMissing);
    if (noCost) {
      this.formError.set(`Llene el costo de ${noCost.product.name}.`);
      return;
    }
    if (this.paidProposal() && !this.isEdit() && !this.initialPaymentSource()) {
      this.formError.set('La nota dice que está pagado: elige de dónde salió el dinero, o quita la propuesta.');
      return;
    }
    if (this.lines().length === 0) {
      this.formError.set('El pedido debe tener al menos una línea.');
      return;
    }
    if (this.initialPaymentSource() && !(Number(this.initialPaymentValue()) > 0)) {
      this.formError.set('Ingresa el monto del pago inicial.');
      return;
    }
    const purchase = this.purchase();
    if (purchase) {
      this.submitEdit(purchase);
      return;
    }
    this.isSubmitting.set(true);
    this.formError.set(null);
    this.purchaseService.registerPurchase({ ...this.buildRequest(), clientRequestId: this.clientRequestId }).subscribe({
      next: purchase => {
        this.toast.success(`Pedido ${purchase.purchaseNumber} registrado.`);
        this.isSubmitting.set(false);
        this.saved.emit(purchase);
      },
      error: err => {
        this.isSubmitting.set(false);
        // COM-27: without an answer the purchase may exist; the same id makes the retry safe
        this.formError.set(isRetryableError(err)
          ? PURCHASE_RETRY_MESSAGE
          : err.error?.message || 'No se pudo registrar el pedido.');
      }
    });
  }

  private submitEdit(purchase: Purchase): void {
    if (!this.reason().trim()) {
      this.formError.set('Escribe el motivo del cambio.');
      return;
    }
    this.isSubmitting.set(true);
    this.formError.set(null);
    this.purchaseService.updatePurchase(purchase.id, this.buildUpdateRequest()).subscribe({
      next: updated => {
        this.toast.success(`Pedido ${updated.purchaseNumber} actualizado.`);
        this.isSubmitting.set(false);
        this.saved.emit(updated);
      },
      error: err => {
        this.isSubmitting.set(false);
        this.formError.set(err.error?.message || 'No se pudo guardar el pedido.');
      }
    });
  }

  onClose(): void {
    if (!this.isSubmitting()) {
      this.close.emit();
    }
  }
}
