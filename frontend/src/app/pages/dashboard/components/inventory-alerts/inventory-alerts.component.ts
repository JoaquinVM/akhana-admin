import { Component, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { Router } from '@angular/router';
import { InventoryService } from '../../../../core/inventory/inventory.service';
import { InventoryAlerts } from '../../../../core/inventory/models/replenishment.models';

/**
 * INV-20: the inventory alerts of the dashboard, each one with a link to its screen: under the minimum (Para pedir),
 * negative stock (Existencias), without movement in 90 days with its value, and the counts of today (Conteo). It loads
 * apart, so the rest of the dashboard does not wait for it nor fails with it.
 */
@Component({
  selector: 'app-inventory-alerts',
  standalone: true,
  imports: [CommonModule],
  templateUrl: './inventory-alerts.component.html',
  styleUrls: ['./inventory-alerts.component.css']
})
export class InventoryAlertsComponent implements OnInit {
  private readonly inventoryService = inject(InventoryService);
  private readonly router = inject(Router);

  readonly alerts = signal<InventoryAlerts | null>(null);
  readonly error = signal<string | null>(null);

  ngOnInit(): void {
    this.inventoryService.getAlerts().subscribe({
      next: alerts => this.alerts.set(alerts),
      error: err => this.error.set(err.error?.message || 'No se pudieron cargar las alertas de inventario.')
    });
  }

  products(count: number): string {
    return count === 1 ? '1 producto' : `${count} productos`;
  }

  // A plain link (it opens in another tab too) that the router follows inside the app
  go(event: MouseEvent, url: string): void {
    if (event.ctrlKey || event.metaKey || event.shiftKey || event.button !== 0) return;
    event.preventDefault();
    this.router.navigateByUrl(url);
  }
}
