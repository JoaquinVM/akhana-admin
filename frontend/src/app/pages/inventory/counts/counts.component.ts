import { Component, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { InventoryService } from '../../../core/inventory/inventory.service';
import { StockCount, countSubject } from '../../../core/inventory/models/inventory.models';
import { CycleCountPlan } from '../../../core/inventory/models/replenishment.models';
import { CycleCountCardComponent } from './components/cycle-count-card/cycle-count-card.component';
import { CategoryService } from '../../../core/category/category.service';
import { Category } from '../../../core/category/models/category.models';
import { IconComponent } from '../../../shared/components/icon/icon.component';

/**
 * INV-05, INV-18: the counts, open and closed, and a new one by category or of loose products. INV-17: what to count
 * today and its cyclic count.
 */
@Component({
  selector: 'app-counts',
  standalone: true,
  imports: [CommonModule, FormsModule, IconComponent, CycleCountCardComponent],
  templateUrl: './counts.component.html',
  styleUrls: ['../inventory-page.css', './counts.component.css']
})
export class CountsComponent implements OnInit {
  private readonly inventoryService = inject(InventoryService);
  private readonly categoryService = inject(CategoryService);
  private readonly router = inject(Router);

  readonly counts = signal<StockCount[]>([]);
  readonly categories = signal<Category[]>([]);
  readonly categoryId = signal<string>('');
  readonly isLoading = signal(true);
  readonly isCreating = signal(false);
  readonly errorMessage = signal<string | null>(null);
  readonly plan = signal<CycleCountPlan | null>(null);
  readonly isCreatingCyclic = signal(false);
  readonly countSubject = countSubject;

  ngOnInit(): void {
    this.categoryService.getCategories(undefined, 'ACTIVO').subscribe({
      next: categories => this.categories.set(categories),
      error: () => this.categories.set([])
    });
    this.load();
    this.loadPlan();
  }

  // INV-17: if it fails, the counts still work; the error says so
  loadPlan(): void {
    this.inventoryService.getCycleCount().subscribe({
      next: plan => this.plan.set(plan),
      error: err => this.errorMessage.set(err.error?.message || 'No se pudo cargar lo que toca contar hoy.')
    });
  }

  startCyclic(): void {
    this.isCreatingCyclic.set(true);
    this.errorMessage.set(null);
    this.inventoryService.createCyclicCount().subscribe({
      next: count => {
        this.isCreatingCyclic.set(false);
        this.router.navigate(['/inventory/counts', count.id]);
      },
      error: err => {
        this.isCreatingCyclic.set(false);
        this.errorMessage.set(err.error?.message || 'No se pudo empezar el conteo cíclico.');
        this.loadPlan();
      }
    });
  }

  openById(id: string): void {
    this.router.navigate(['/inventory/counts', id]);
  }

  load(): void {
    this.isLoading.set(true);
    this.inventoryService.getCounts().subscribe({
      next: counts => {
        this.counts.set(counts);
        this.isLoading.set(false);
      },
      error: err => {
        this.isLoading.set(false);
        this.errorMessage.set(err.error?.message || 'No se pudieron cargar los conteos.');
      }
    });
  }

  create(): void {
    this.isCreating.set(true);
    this.errorMessage.set(null);
    this.inventoryService.createCount(this.categoryId() || null).subscribe({
      next: count => {
        this.isCreating.set(false);
        this.router.navigate(['/inventory/counts', count.id]);
      },
      error: err => {
        this.isCreating.set(false);
        this.errorMessage.set(err.error?.message || 'No se pudo empezar el conteo.');
      }
    });
  }

  open(count: StockCount): void {
    this.router.navigate(['/inventory/counts', count.id]);
  }

  statusLabel(count: StockCount): string {
    return count.status === 'ABIERTO' ? 'Abierto' : count.status === 'CONFIRMADO' ? 'Confirmado' : 'Descartado';
  }
}
