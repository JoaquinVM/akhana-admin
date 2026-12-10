import { NavGroup } from './models/navigation.models';
import { Role } from '../auth/models/auth.models';

/**
 * Permissions per screen (table 2.2 of specs/requirements.md): whoever enters a screen can do everything in it.
 * Same keys as the backend Permission enum, which requires them on every endpoint with @PreAuthorize.
 * Roles group permissions; the user does not pick them one by one.
 */
export const PERMISSIONS = {
  POS: 'POS',
  SALES_HISTORY: 'SALES_HISTORY',
  CASH_HISTORY: 'CASH_HISTORY',
  PRODUCTS: 'PRODUCTS',
  CATEGORIES: 'CATEGORIES',
  TAGS: 'TAGS',
  SUPPLIERS: 'SUPPLIERS',
  PURCHASES: 'PURCHASES',
  DEBTS: 'DEBTS',
  CONSUMPTIONS: 'CONSUMPTIONS',
  FINANCES_SUMMARY: 'FINANCES_SUMMARY',
  FINANCES_TRANSACTIONS: 'FINANCES_TRANSACTIONS',
  FINANCES_ACCOUNTS: 'FINANCES_ACCOUNTS',
  FINANCES_CATEGORIES: 'FINANCES_CATEGORIES',
  REPORTS: 'REPORTS',
  DASHBOARD: 'DASHBOARD',
  USERS: 'USERS',
  // V2 · Inventario: Existencias, Kardex, Conteo, Para pedir and Reportes de inventario (INV-01 to INV-05, INV-18,
  // INV-04, INV-17, INV-19 to INV-21)
  INVENTORY_STOCK: 'INVENTORY_STOCK',
  INVENTORY_KARDEX: 'INVENTORY_KARDEX',
  INVENTORY_COUNTS: 'INVENTORY_COUNTS',
  INVENTORY_REORDER: 'INVENTORY_REORDER',
  INVENTORY_REPORTS: 'INVENTORY_REPORTS'
} as const;

export type PermissionKey = (typeof PERMISSIONS)[keyof typeof PERMISSIONS];

export interface RoleOption {
  value: Role;
  label: string;
  description: string;
}

export const ROLE_OPTIONS: RoleOption[] = [
  {
    value: 'OPERATOR',
    label: 'Operador',
    description: 'POS (caja, ventas, gastos y sus anulaciones), historiales de ventas y cajas, catálogo, proveedores, pedidos con sus pagos, deudas con personas, consumos internos e inventario (existencias, kardex, conteos y para pedir). No entra a finanzas, reportes ni usuarios.'
  },
  {
    value: 'ADMINISTRATOR',
    label: 'Administrador',
    description: 'Todas las pantallas: lo del operador más dashboard, finanzas, reportes (también los de inventario) y usuarios.'
  }
];

export function roleLabel(role: Role | null | undefined): string {
  return ROLE_OPTIONS.find(option => option.value === role)?.label ?? '';
}

export const NAVIGATION_CONFIG: NavGroup[] = [
  // H17: the administrator's home is the first item, out of Finanzas
  {
    id: 'home',
    label: 'Inicio',
    link: { label: 'Tablero', route: '/dashboard', permissionKey: PERMISSIONS.DASHBOARD },
    children: []
  },
  {
    id: 'sales',
    label: 'Ventas',
    children: [
      {
        label: 'POS',
        route: '/pos',
        badge: 'Cerrada',
        permissionKey: PERMISSIONS.POS
      },
      {
        label: 'Ventas',
        route: '/sales',
        caption: 'Historial',
        permissionKey: PERMISSIONS.SALES_HISTORY
      },
      {
        label: 'Consumos',
        route: '/consumptions',
        caption: 'Al costo',
        permissionKey: PERMISSIONS.CONSUMPTIONS
      },
      {
        label: 'Historial de cajas',
        route: '/cash/history',
        caption: 'Cajas',
        permissionKey: PERMISSIONS.CASH_HISTORY
      }
    ]
  },
  {
    id: 'finances',
    label: 'Finanzas',
    children: [
      {
        label: 'Resumen',
        route: '/finances/summary',
        permissionKey: PERMISSIONS.FINANCES_SUMMARY
      },
      {
        label: 'Transacciones',
        route: '/finances/transactions',
        permissionKey: PERMISSIONS.FINANCES_TRANSACTIONS
      },
      {
        label: 'Cuentas',
        route: '/finances/accounts',
        permissionKey: PERMISSIONS.FINANCES_ACCOUNTS
      },
      {
        // H17: told apart from the product categories of Catálogo
        label: 'Categorías de movimientos',
        route: '/finances/categories',
        permissionKey: PERMISSIONS.FINANCES_CATEGORIES
      },
      {
        label: 'Reportes',
        route: '/reports',
        permissionKey: PERMISSIONS.REPORTS
      }
    ]
  },
  {
    id: 'catalog',
    label: 'Catálogo',
    children: [
      {
        label: 'Productos',
        route: '/products',
        permissionKey: PERMISSIONS.PRODUCTS
      },
      {
        label: 'Categorías',
        route: '/categories',
        permissionKey: PERMISSIONS.CATEGORIES
      },
      {
        label: 'Etiquetas',
        route: '/tags',
        permissionKey: PERMISSIONS.TAGS
      }
    ]
  },
  {
    id: 'inventory',
    label: 'Inventario',
    children: [
      {
        label: 'Existencias',
        route: '/inventory/stock',
        caption: 'Stock',
        permissionKey: PERMISSIONS.INVENTORY_STOCK
      },
      {
        label: 'Kardex',
        route: '/inventory/kardex',
        permissionKey: PERMISSIONS.INVENTORY_KARDEX
      },
      {
        label: 'Conteo',
        route: '/inventory/counts',
        permissionKey: PERMISSIONS.INVENTORY_COUNTS
      },
      {
        label: 'Para pedir',
        route: '/inventory/reorder',
        caption: 'Bajo el mínimo',
        permissionKey: PERMISSIONS.INVENTORY_REORDER
      },
      {
        label: 'Reportes de inventario',
        route: '/inventory/reports',
        caption: 'Valor y rotación',
        permissionKey: PERMISSIONS.INVENTORY_REPORTS
      }
    ]
  },
  {
    id: 'purchases',
    label: 'Compras',
    children: [
      {
        label: 'Pedidos',
        route: '/purchases',
        permissionKey: PERMISSIONS.PURCHASES
      },
      {
        label: 'Deudas',
        route: '/debts',
        permissionKey: PERMISSIONS.DEBTS
      },
      {
        label: 'Proveedores',
        route: '/suppliers',
        permissionKey: PERMISSIONS.SUPPLIERS
      }
    ]
  },
  {
    id: 'security',
    label: 'Seguridad',
    children: [
      {
        label: 'Usuarios',
        route: '/users',
        permissionKey: PERMISSIONS.USERS
      }
    ]
  }
];
