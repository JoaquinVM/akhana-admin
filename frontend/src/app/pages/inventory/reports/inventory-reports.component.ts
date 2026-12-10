import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { InventoryService } from '../../../core/inventory/inventory.service';
import {
  InventoryReport, InventoryReportRow, InventoryReportSort, InventoryReportView, coverageText, sortReportRows
} from '../../../core/inventory/models/inventory-report.models';
import { stockQuantityText } from '../../../core/inventory/models/inventory.models';
import { normalizeSearchText as normalizeText } from '../../../shared/utils/product-search';
import { ReportExportButtonComponent } from '../../reports/components/export-button/report-export-button.component';

/**
 * INV-21 · Reportes de inventario (only the administrator): value at cost and at sale price, days of coverage, rotation
 * and profit per Bs in stock, by product, category and supplier, for a range (by default, the last 90 days), and
 * their export to Excel.
 */
@Component({
  selector: 'app-inventory-reports',
  standalone: true,
  imports: [CommonModule, FormsModule, ReportExportButtonComponent],
  templateUrl: './inventory-reports.component.html',
  styleUrls: ['../inventory-page.css', './inventory-reports.component.css']
})
export class InventoryReportsComponent implements OnInit {
  private readonly inventoryService = inject(InventoryService);

  readonly report = signal<InventoryReport | null>(null);
  readonly isLoading = signal(true);
  readonly errorMessage = signal<string | null>(null);
  readonly fromDate = signal('');
  readonly toDate = signal('');
  readonly view = signal<InventoryReportView>('products');
  readonly sortBy = signal<InventoryReportSort>('stockValue');
  readonly search = signal('');

  readonly views: { value: InventoryReportView; label: string }[] = [
    { value: 'products', label: 'Por producto' },
    { value: 'categories', label: 'Por categoría' },
    { value: 'suppliers', label: 'Por proveedor' }
  ];

  readonly sorts: { value: InventoryReportSort; label: string }[] = [
    { value: 'stockValue', label: 'Valor a costo' },
    { value: 'rotationValue', label: 'Rotación' },
    { value: 'profitPerBs', label: 'Utilidad por Bs en stock' },
    { value: 'coverageDays', label: 'Días de cobertura' },
    { value: 'name', label: 'Nombre' }
  ];

  readonly coverageText = coverageText;

  readonly rows = computed(() => {
    const report = this.report();
    if (!report) return [];
    const term = normalizeText(this.search().trim());
    const rows = report[this.view()].filter(row => !term
      || normalizeText(`${row.code ?? ''} ${row.name} ${row.categoryName ?? ''} ${row.supplierName ?? ''}`).includes(term));
    return sortReportRows(rows, this.sortBy());
  });

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.isLoading.set(true);
    this.errorMessage.set(null);
    this.inventoryService.getReport(this.fromDate() || null, this.toDate() || null).subscribe({
      next: report => {
        this.report.set(report);
        this.fromDate.set(report.from);
        this.toDate.set(report.to);
        this.isLoading.set(false);
      },
      error: err => {
        this.isLoading.set(false);
        this.errorMessage.set(err.error?.message || 'No se pudo cargar el reporte de inventario.');
      }
    });
  }

  onFromDate(value: string): void {
    this.fromDate.set(value);
    this.load();
  }

  onToDate(value: string): void {
    this.toDate.set(value);
    this.load();
  }

  qty(value: number | null, row: InventoryReportRow): string {
    return value == null ? '—' : stockQuantityText(value, row.saleUnit);
  }

  // An average is not whole: «1.78» units or «0.367 kg»
  average(value: number | null, row: InventoryReportRow): string {
    if (value == null) return '—';
    return row.saleUnit === 'KILOGRAM'
      ? `${value.toFixed(3)} kg`
      : value.toLocaleString('en-US', { maximumFractionDigits: 2 });
  }

  ratio(value: number | null): string {
    return value == null ? '—' : value.toFixed(2);
  }
}
