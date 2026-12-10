import { SaleUnit } from '../../product/models/product.models';

// INV-13: a customer return at the POS, with the cash session open and without looking for the sale
export interface CustomerReturn {
  id: string;
  returnNumber: string;
  cashSessionId: string;
  operationDate: string;
  productId: string;
  productName: string;
  productCode: string | null;
  saleUnit: SaleUnit;
  quantity: number;
  amount: number;
  // True: back to sale; false: waste
  restock: boolean;
  comment: string | null;
  status: 'ACTIVO' | 'ANULADO';
  createdBy: string;
  createdAt: string;
  voidedBy: string | null;
  voidedAt: string | null;
  voidReason: string | null;
}

export interface CustomerReturnRequest {
  clientRequestId?: string;
  productId: string;
  quantity: number;
  amount: number;
  restock: boolean;
  comment: string | null;
}
