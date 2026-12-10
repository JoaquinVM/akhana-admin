import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { CustomerReturn, CustomerReturnRequest } from './models/customer-return.models';

// INV-13: customer returns, with the POS permission
@Injectable({ providedIn: 'root' })
export class CustomerReturnService {
  private readonly http = inject(HttpClient);
  private readonly apiUrl = '/api/customer-returns';

  registerReturn(request: CustomerReturnRequest): Observable<CustomerReturn> {
    return this.http.post<CustomerReturn>(this.apiUrl, request);
  }

  getSessionReturns(sessionId: string): Observable<CustomerReturn[]> {
    return this.http.get<CustomerReturn[]>(`${this.apiUrl}/session/${sessionId}`);
  }

  voidReturn(id: string, voidReason: string): Observable<CustomerReturn> {
    return this.http.post<CustomerReturn>(`${this.apiUrl}/${id}/void`, { voidReason });
  }
}
