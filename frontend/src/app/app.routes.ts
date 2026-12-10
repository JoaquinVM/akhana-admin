import { inject } from '@angular/core';
import { Routes } from '@angular/router';
import { LoginComponent } from './pages/login/login.component';
import { ChangePasswordComponent } from './pages/change-password/change-password.component';
import { MainLayoutComponent } from './layout/main-layout/main-layout.component';
import { SectionPageComponent } from './pages/section-page/section-page.component';
import { SuppliersComponent } from './pages/suppliers/suppliers.component';
import { CategoriesComponent } from './pages/categories/categories.component';
import { TagsComponent } from './pages/tags/tags.component';
import { PosComponent } from './pages/pos/pos.component';
import { CashHistoryComponent } from './pages/cash/cash-history/cash-history.component';
import { FinanceSummaryComponent } from './pages/finances/summary/finance-summary.component';
import { AccountsComponent } from './pages/finances/accounts/accounts.component';
import { FinancialCategoriesComponent } from './pages/finances/categories/categories.component';
import { UsersComponent } from './pages/security/users/users.component';
import { authGuard, guestGuard, sessionGuard } from './core/auth/auth.guard';
import { permissionGuard } from './core/auth/permission.guard';
import { PERMISSIONS } from './core/navigation/navigation.config';
import { AuthService } from './core/auth/auth.service';

// DSH-04: whoever has the dashboard starts there; everyone else in the POS
export const homeRedirect = () => inject(AuthService).hasPermission(PERMISSIONS.DASHBOARD) ? 'dashboard' : 'pos';

export const routes: Routes = [
  {
    path: 'login',
    component: LoginComponent,
    canActivate: [guestGuard]
  },
  {
    path: 'change-password',
    component: ChangePasswordComponent,
    canActivate: [sessionGuard]
  },
  {
    path: '',
    component: MainLayoutComponent,
    canActivate: [authGuard],
    children: [
      {
        path: 'pos',
        component: PosComponent,
        canActivate: [permissionGuard],
        data: { permission: PERMISSIONS.POS }
      },
      {
        path: 'pos/sale',
        // Lazy loaded: with at-cost and credit checkout the initial bundle went over 1 MB
        loadComponent: () =>
          import('./pages/pos/register-sale/register-sale.component').then(m => m.RegisterSaleComponent),
        canActivate: [permissionGuard],
        data: { permission: PERMISSIONS.POS }
      },
      // V2 · Inventario, lazy loaded like the other screens added after the initial bundle reached its budget
      {
        path: 'inventory/stock',
        loadComponent: () => import('./pages/inventory/stock/stock.component').then(m => m.StockComponent),
        canActivate: [permissionGuard],
        data: { permission: PERMISSIONS.INVENTORY_STOCK }
      },
      {
        path: 'inventory/kardex',
        loadComponent: () => import('./pages/inventory/kardex/kardex.component').then(m => m.KardexComponent),
        canActivate: [permissionGuard],
        data: { permission: PERMISSIONS.INVENTORY_KARDEX }
      },
      {
        path: 'inventory/counts',
        loadComponent: () => import('./pages/inventory/counts/counts.component').then(m => m.CountsComponent),
        canActivate: [permissionGuard],
        data: { permission: PERMISSIONS.INVENTORY_COUNTS }
      },
      {
        path: 'inventory/reorder',
        loadComponent: () => import('./pages/inventory/reorder/reorder.component').then(m => m.ReorderComponent),
        canActivate: [permissionGuard],
        data: { permission: PERMISSIONS.INVENTORY_REORDER }
      },
      {
        path: 'inventory/reports',
        loadComponent: () => import('./pages/inventory/reports/inventory-reports.component').then(m => m.InventoryReportsComponent),
        canActivate: [permissionGuard],
        data: { permission: PERMISSIONS.INVENTORY_REPORTS }
      },
      {
        path: 'inventory/counts/:id',
        loadComponent: () => import('./pages/inventory/counts/count-detail.component').then(m => m.CountDetailComponent),
        canActivate: [permissionGuard],
        data: { permission: PERMISSIONS.INVENTORY_COUNTS }
      },
      {
        path: 'cash/history',
        component: CashHistoryComponent,
        canActivate: [permissionGuard],
        data: { permission: PERMISSIONS.CASH_HISTORY }
      },
      {
        path: 'sales',
        // Lazy loaded: the initial bundle is at its budget limit (1 MB)
        loadComponent: () => import('./pages/sales/sales-history.component').then(m => m.SalesHistoryComponent),
        canActivate: [permissionGuard],
        data: { permission: PERMISSIONS.SALES_HISTORY }
      },
      {
        path: 'finances',
        redirectTo: 'finances/summary',
        pathMatch: 'full'
      },
      {
        path: 'finances/summary',
        component: FinanceSummaryComponent,
        canActivate: [permissionGuard],
        data: { permission: PERMISSIONS.FINANCES_SUMMARY }
      },
      {
        path: 'finances/transactions',
        // Lazy loaded, like the other screens only the administrator uses: the initial bundle stays under 1 MB
        loadComponent: () => import('./pages/finances/transactions/transactions.component').then(m => m.TransactionsComponent),
        canActivate: [permissionGuard],
        data: { permission: PERMISSIONS.FINANCES_TRANSACTIONS }
      },
      {
        path: 'finances/accounts',
        component: AccountsComponent,
        canActivate: [permissionGuard],
        data: { permission: PERMISSIONS.FINANCES_ACCOUNTS }
      },
      {
        path: 'finances/categories',
        component: FinancialCategoriesComponent,
        canActivate: [permissionGuard],
        data: { permission: PERMISSIONS.FINANCES_CATEGORIES }
      },
      {
        path: 'dashboard',
        // Lazy loaded: the initial bundle is over its budget (DSH-01 to DSH-04)
        loadComponent: () => import('./pages/dashboard/dashboard.component').then(m => m.DashboardComponent),
        canActivate: [permissionGuard],
        data: { permission: PERMISSIONS.DASHBOARD }
      },
      {
        path: 'reports',
        // Lazy loaded: the initial bundle is at its budget limit (1 MB)
        loadComponent: () => import('./pages/reports/reports.component').then(m => m.ReportsComponent),
        canActivate: [permissionGuard],
        data: { permission: PERMISSIONS.REPORTS }
      },
      {
        path: 'products',
        // Lazy so the initial bundle stays within its budget with the photo components (CAT-12)
        loadComponent: () => import('./pages/products/products.component').then(m => m.ProductsComponent),
        canActivate: [permissionGuard],
        data: { permission: PERMISSIONS.PRODUCTS }
      },
      {
        path: 'products/boxes',
        // COM-10: boxes sold as products become packages, one by one, in its own page
        loadComponent: () => import('./pages/products/box-conversion/box-conversion.component').then(m => m.BoxConversionComponent),
        canActivate: [permissionGuard],
        data: { permission: PERMISSIONS.PRODUCTS }
      },
      {
        path: 'products/barcodes',
        // CAT-10: long work done in batches, in its own page
        loadComponent: () => import('./pages/products/barcode-loading/barcode-loading.component').then(m => m.BarcodeLoadingComponent),
        canActivate: [permissionGuard],
        data: { permission: PERMISSIONS.PRODUCTS }
      },
      {
        path: 'categories',
        component: CategoriesComponent,
        canActivate: [permissionGuard],
        data: { permission: PERMISSIONS.CATEGORIES }
      },
      {
        path: 'tags',
        component: TagsComponent,
        canActivate: [permissionGuard],
        data: { permission: PERMISSIONS.TAGS }
      },
      {
        path: 'suppliers',
        component: SuppliersComponent,
        canActivate: [permissionGuard],
        data: { permission: PERMISSIONS.SUPPLIERS }
      },
      {
        path: 'consumptions',
        // Lazy loaded: the initial bundle is at its budget limit (1 MB)
        loadComponent: () => import('./pages/consumptions/consumptions.component').then(m => m.ConsumptionsComponent),
        canActivate: [permissionGuard],
        data: { permission: PERMISSIONS.CONSUMPTIONS }
      },
      {
        path: 'purchases',
        // Lazy loaded: keeps the initial bundle within budget (returns to the supplier, INV-16)
        loadComponent: () => import('./pages/purchases/purchases.component').then(m => m.PurchasesComponent),
        canActivate: [permissionGuard],
        data: { permission: PERMISSIONS.PURCHASES }
      },
      {
        path: 'debts',
        // Lazy loaded: keeps the initial bundle within budget
        loadComponent: () => import('./pages/debts/debts.component').then(m => m.DebtsComponent),
        canActivate: [permissionGuard],
        data: { permission: PERMISSIONS.DEBTS }
      },
      {
        path: 'users',
        component: UsersComponent,
        canActivate: [permissionGuard],
        data: { permission: PERMISSIONS.USERS }
      },
      {
        path: 'unauthorized',
        component: SectionPageComponent,
        data: {
          title: 'Acceso Restringido',
          subtitle: 'No tienes permiso para ninguna pantalla. Pídeselo al administrador.'
        }
      },
      {
        path: '',
        redirectTo: homeRedirect,
        pathMatch: 'full'
      }
    ]
  },
  {
    // An unknown address goes home, where homeRedirect decides (DSH-04)
    path: '**',
    redirectTo: ''
  }
];
