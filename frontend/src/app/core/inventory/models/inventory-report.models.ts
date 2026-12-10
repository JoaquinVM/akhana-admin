import { SaleUnit } from '../../product/models/product.models';

// INV-21: a product, a category or a supplier. Quantities and days only come with a product
export interface InventoryReportRow {
  id: string | null;
  code: string | null;
  name: string;
  categoryName: string | null;
  supplierName: string | null;
  saleUnit: SaleUnit | null;
  productCount: number;
  days: number | null;
  stock: number | null;
  stockValue: number;
  saleValue: number;
  soldQuantity: number | null;
  soldCost: number;
  averageQuantity: number | null;
  averageValue: number | null;
  rotationUnits: number | null;
  rotationValue: number | null;
  profit: number;
  profitPerBs: number | null;
  coverageDays: number | null;
}

export interface InventoryReport {
  from: string;
  to: string;
  totals: InventoryReportRow;
  products: InventoryReportRow[];
  categories: InventoryReportRow[];
  suppliers: InventoryReportRow[];
}

export type InventoryReportView = 'products' | 'categories' | 'suppliers';

export type InventoryReportSort = 'stockValue' | 'rotationValue' | 'profitPerBs' | 'coverageDays' | 'name';

// Highest first; what has nothing to divide by goes last
export function sortReportRows(rows: InventoryReportRow[], by: InventoryReportSort): InventoryReportRow[] {
  if (by === 'name') {
    return [...rows].sort((a, b) => a.name.localeCompare(b.name, 'es'));
  }
  return [...rows].sort((a, b) => {
    const x = a[by];
    const y = b[by];
    if (x == null && y == null) return a.name.localeCompare(b.name, 'es');
    if (x == null) return 1;
    if (y == null) return -1;
    return y - x || a.name.localeCompare(b.name, 'es');
  });
}

// «12 días», «1 día» or «Sin ventas»
export function coverageText(days: number | null): string {
  if (days == null) return 'Sin ventas';
  return days === 1 ? '1 día' : `${days} días`;
}
