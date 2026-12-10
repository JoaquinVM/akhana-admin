import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import {
  Kardex, StockAdjustmentRequest, StockCount, StockCountLineRequest, StockCountReview, StockItem, StockLevel
} from './models/inventory.models';
import {
  CycleCountPlan, InventoryAlerts, InventorySettings, InventorySettingsRequest, Reorder, ReorderPurchase, ReorderPurchaseRequest,
  StockMinimum
} from './models/replenishment.models';
import { InventoryReport } from './models/inventory-report.models';

// V2 · Inventario: Existencias, Kardex, Conteo and Para pedir (INV-01 to INV-05, INV-18, INV-04, INV-19)
@Injectable({
  providedIn: 'root'
})
export class InventoryService {
  private readonly http = inject(HttpClient);
  private readonly apiUrl = '/api/inventory';

  getStock(categoryId?: string | null): Observable<StockItem[]> {
    let params = new HttpParams();
    if (categoryId) params = params.set('categoryId', categoryId);
    return this.http.get<StockItem[]>(`${this.apiUrl}/stock`, { params });
  }

  getLevels(): Observable<StockLevel[]> {
    return this.http.get<StockLevel[]>(`${this.apiUrl}/levels`);
  }

  getKardex(productId: string, from?: string | null, to?: string | null): Observable<Kardex> {
    let params = new HttpParams();
    if (from) params = params.set('from', from);
    if (to) params = params.set('to', to);
    return this.http.get<Kardex>(`${this.apiUrl}/products/${productId}/kardex`, { params });
  }

  adjust(productId: string, request: StockAdjustmentRequest): Observable<Kardex> {
    return this.http.post<Kardex>(`${this.apiUrl}/products/${productId}/adjustments`, request);
  }

  getCounts(): Observable<StockCount[]> {
    return this.http.get<StockCount[]>(`${this.apiUrl}/counts`);
  }

  createCount(categoryId: string | null): Observable<StockCount> {
    return this.http.post<StockCount>(`${this.apiUrl}/counts`, { categoryId });
  }

  // INV-17: the list of the day and its cyclic count
  getCycleCount(): Observable<CycleCountPlan> {
    return this.http.get<CycleCountPlan>(`${this.apiUrl}/cycle-count`);
  }

  createCyclicCount(): Observable<StockCount> {
    return this.http.post<StockCount>(`${this.apiUrl}/counts`, { cyclic: true });
  }

  getCount(id: string): Observable<StockCount> {
    return this.http.get<StockCount>(`${this.apiUrl}/counts/${id}`);
  }

  saveCountLine(countId: string, productId: string, request: StockCountLineRequest): Observable<StockCount> {
    return this.http.put<StockCount>(`${this.apiUrl}/counts/${countId}/lines/${productId}`, request);
  }

  reviewCount(id: string): Observable<StockCountReview> {
    return this.http.get<StockCountReview>(`${this.apiUrl}/counts/${id}/review`);
  }

  confirmCount(id: string): Observable<StockCount> {
    return this.http.post<StockCount>(`${this.apiUrl}/counts/${id}/confirm`, {});
  }

  discardCount(id: string): Observable<StockCount> {
    return this.http.post<StockCount>(`${this.apiUrl}/counts/${id}/discard`, {});
  }

  // INV-19 · Para pedir
  getReorder(): Observable<Reorder> {
    return this.http.get<Reorder>(`${this.apiUrl}/reorder`);
  }

  orderFromSupplier(request: ReorderPurchaseRequest): Observable<ReorderPurchase> {
    return this.http.post<ReorderPurchase>(`${this.apiUrl}/reorder/purchases`, request);
  }

  getSettings(): Observable<InventorySettings> {
    return this.http.get<InventorySettings>(`${this.apiUrl}/settings`);
  }

  updateSettings(request: InventorySettingsRequest): Observable<InventorySettings> {
    return this.http.put<InventorySettings>(`${this.apiUrl}/settings`, request);
  }

  // INV-04: null goes back to the suggested minimum
  setMinimum(productId: string, minimum: number | null): Observable<StockMinimum> {
    return this.http.put<StockMinimum>(`${this.apiUrl}/products/${productId}/minimum`, { minimum });
  }

  // INV-20: in the dashboard
  getAlerts(): Observable<InventoryAlerts> {
    return this.http.get<InventoryAlerts>(`${this.apiUrl}/alerts`);
  }

  // INV-21: without dates, the last 90 days; the export goes through ReportService ('inventory')
  getReport(from?: string | null, to?: string | null): Observable<InventoryReport> {
    let params = new HttpParams();
    if (from) params = params.set('from', from);
    if (to) params = params.set('to', to);
    return this.http.get<InventoryReport>(`${this.apiUrl}/reports`, { params });
  }
}
