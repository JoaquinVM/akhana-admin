import { SaleUnit } from '../../product/models/product.models';
import { StockPackage, stockQuantityText } from './inventory.models';

// INV-04, INV-19: the parameters of the minimum and of Para pedir, in days
export interface InventorySettings {
  salesWindowDays: number;
  safetyDays: number;
  defaultLeadDays: number;
  orderCoverDays: number;
  updatedBy: string | null;
  updatedAt: string | null;
}

export type InventorySettingsRequest = Pick<InventorySettings,
  'salesWindowDays' | 'safetyDays' | 'defaultLeadDays' | 'orderCoverDays'>;

// INV-04: the minimum of a product after fixing it by hand (manualMinimum null: back to the suggested one)
export interface StockMinimum {
  productId: string;
  suggestedMinimum: number;
  manualMinimum: number | null;
  minimum: number;
  changedBy: string | null;
  changedAt: string | null;
}

export interface OrderPackage {
  id: string;
  name: string;
  baseQuantity: number;
}

// INV-19: a product under its minimum and what to order, in the package of its last purchase if it is still active
export interface ReorderRow {
  productId: string;
  code: string;
  name: string;
  saleUnit: SaleUnit;
  stock: number;
  incoming: number;
  minimum: number;
  suggestedMinimum: number;
  manualMinimum: boolean;
  dailySales: number;
  quantity: number;
  orderPackage: OrderPackage | null;
  packageQuantity: number | null;
  unitCost: number;
  estimatedSubtotal: number;
  packages: StockPackage[];
}

// supplierId null: the products without supplier, which cannot be ordered from here
export interface ReorderSupplierGroup {
  supplierId: string | null;
  supplierName: string;
  phone: string | null;
  whatsappPhone: string | null;
  leadDays: number;
  leadMeasured: boolean;
  estimatedTotal: number;
  rows: ReorderRow[];
}

export interface Reorder {
  settings: InventorySettings;
  products: number;
  suppliers: ReorderSupplierGroup[];
}

export interface ReorderPurchaseLine {
  productId: string;
  presentationId: string | null;
  quantity: number;
}

export interface ReorderPurchaseRequest {
  supplierId: string;
  clientRequestId: string;
  lines: ReorderPurchaseLine[];
}

// whatsappUrl null: the supplier has no cell phone, the message is copied
export interface ReorderPurchase {
  purchaseId: string;
  purchaseNumber: string;
  supplierName: string;
  message: string;
  whatsappUrl: string | null;
}

// «1 Caja ×12 (12 u)», «5 u» or «1.500 kg»: what a row orders
export function orderText(row: Pick<ReorderRow, 'quantity' | 'saleUnit' | 'orderPackage' | 'packageQuantity'>): string {
  if (row.orderPackage && row.packageQuantity != null) {
    return `${row.packageQuantity} ${row.orderPackage.name} (${stockQuantityText(row.quantity, row.saleUnit)}${row.saleUnit === 'UNIT' ? ' u' : ''})`;
  }
  return row.saleUnit === 'KILOGRAM' ? stockQuantityText(row.quantity, row.saleUnit) : `${Math.round(row.quantity)} u`;
}

// «Tarda 3 días» (measured with its purchases) or «Tarda 7 días (por defecto)»
export function leadText(group: Pick<ReorderSupplierGroup, 'leadDays' | 'leadMeasured'>): string {
  const days = group.leadDays === 1 ? '1 día' : `${group.leadDays} días`;
  return group.leadMeasured ? `Tarda ${days}` : `Tarda ${days} (por defecto: sin pedidos entregados)`;
}

// The quantity a line asks for in its own unit (packages, units or kilos): whole, or with 3 decimals by kilo
export function lineQuantityError(quantity: number | null, row: Pick<ReorderRow, 'saleUnit' | 'orderPackage' | 'name'>): string | null {
  if (quantity == null || !Number.isFinite(quantity) || quantity <= 0) {
    return `La cantidad de '${row.name}' debe ser mayor a 0.`;
  }
  const whole = row.orderPackage != null || row.saleUnit === 'UNIT';
  if (whole && !Number.isInteger(quantity)) {
    return `La cantidad de '${row.name}' debe ser entera.`;
  }
  if (!whole && Math.round(quantity * 1000) !== quantity * 1000) {
    return `La cantidad de '${row.name}' admite hasta 3 decimales.`;
  }
  return null;
}

// INV-17: a product to count today, by the ABC of its profit of 90 days
export type AbcClass = 'A' | 'B' | 'C';

export interface CycleCountItem {
  productId: string;
  code: string;
  name: string;
  categoryName: string | null;
  abcClass: AbcClass;
  profit: number;
  lastCountedAt: string | null;
  dueDate: string;
  overdueDays: number;
  countedToday: boolean;
}

export interface CountAccuracy {
  days: number;
  countedProducts: number;
  exactProducts: number;
  exactPercent: number | null;
  differenceValue: number;
}

// INV-17: the list of the day (stable during the day), the classes, the quota and the accuracy of the counts
export interface CycleCountPlan {
  date: string;
  dailyQuota: number;
  productsA: number;
  productsB: number;
  productsC: number;
  due: number;
  pending: number;
  openCountId: string | null;
  openCountNumber: number | null;
  items: CycleCountItem[];
  accuracy: CountAccuracy;
}

// «Cada 2 semanas», «Cada mes», «Cada trimestre»
export const ABC_FREQUENCY: Record<AbcClass, string> = {
  A: 'cada 2 semanas',
  B: 'cada mes',
  C: 'cada trimestre'
};

// «Hoy», «1 día de atraso», «5 días de atraso»
export function overdueText(days: number): string {
  if (days <= 0) return 'Le toca hoy';
  return days === 1 ? '1 día de atraso' : `${days} días de atraso`;
}

// INV-20: the inventory alerts of the dashboard
export interface InventoryAlerts {
  belowMinimum: number;
  negativeStock: number;
  withoutMovement: number;
  withoutMovementValue: number;
  countsToday: number;
  countsPending: number;
}
