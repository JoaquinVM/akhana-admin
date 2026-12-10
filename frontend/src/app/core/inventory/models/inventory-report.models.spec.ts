import { coverageText, sortReportRows } from './inventory-report.models';

describe('inventory-report.models', () => {
  const row = (name: string, stockValue: number, rotationValue: number | null): any =>
    ({ name, stockValue, rotationValue, profitPerBs: null, coverageDays: null });

  it('INV-21: ordena de mayor a menor y deja al final lo que no tiene con qué dividir', () => {
    const rows = [row('Sal', 10, null), row('Miel', 300, 0.5), row('Té', 150, 1.2)];
    expect(sortReportRows(rows, 'stockValue').map(r => r.name)).toEqual(['Miel', 'Té', 'Sal']);
    expect(sortReportRows(rows, 'rotationValue').map(r => r.name)).toEqual(['Té', 'Miel', 'Sal']);
    expect(sortReportRows(rows, 'name').map(r => r.name)).toEqual(['Miel', 'Sal', 'Té']);
  });

  it('INV-21: los días de cobertura, o «Sin ventas»', () => {
    expect(coverageText(15)).toBe('15 días');
    expect(coverageText(1)).toBe('1 día');
    expect(coverageText(null)).toBe('Sin ventas');
  });
});
