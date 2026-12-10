import { leadText, lineQuantityError, orderText } from './replenishment.models';

describe('replenishment.models', () => {
  const box = { id: 'box', name: 'Caja ×12', baseQuantity: 12 };

  it('INV-19: lo sugerido se lee en el empaque de la última compra, en unidades o en kilos', () => {
    expect(orderText({ quantity: 12, saleUnit: 'UNIT', orderPackage: box, packageQuantity: 1 })).toBe('1 Caja ×12 (12 u)');
    expect(orderText({ quantity: 9, saleUnit: 'UNIT', orderPackage: null, packageQuantity: null })).toBe('9 u');
    expect(orderText({ quantity: 1.5, saleUnit: 'KILOGRAM', orderPackage: null, packageQuantity: null })).toBe('1.500 kg');
    expect(orderText({ quantity: 0.5, saleUnit: 'KILOGRAM', orderPackage: { id: 'b', name: 'Bolsa 250 g', baseQuantity: 0.25 },
      packageQuantity: 2 })).toBe('2 Bolsa 250 g (0.500 kg)');
  });

  it('INV-04: los días del proveedor dicen si salen de sus pedidos o son los de por defecto', () => {
    expect(leadText({ leadDays: 3, leadMeasured: true })).toBe('Tarda 3 días');
    expect(leadText({ leadDays: 1, leadMeasured: true })).toBe('Tarda 1 día');
    expect(leadText({ leadDays: 7, leadMeasured: false })).toBe('Tarda 7 días (por defecto: sin pedidos entregados)');
  });

  it('INV-19: los empaques y las unidades se piden enteros; los kilos, hasta el gramo', () => {
    const tea = { name: 'Té verde', saleUnit: 'UNIT' as const, orderPackage: null };
    expect(lineQuantityError(2, tea)).toBeNull();
    expect(lineQuantityError(0, tea)).toBe("La cantidad de 'Té verde' debe ser mayor a 0.");
    expect(lineQuantityError(1.5, tea)).toBe("La cantidad de 'Té verde' debe ser entera.");
    const nuts = { name: 'Nuez', saleUnit: 'KILOGRAM' as const, orderPackage: null };
    expect(lineQuantityError(1.25, nuts)).toBeNull();
    expect(lineQuantityError(1.2345, nuts)).toBe("La cantidad de 'Nuez' admite hasta 3 decimales.");
    expect(lineQuantityError(1.5, { ...nuts, orderPackage: box })).toBe("La cantidad de 'Nuez' debe ser entera.");
  });
});
