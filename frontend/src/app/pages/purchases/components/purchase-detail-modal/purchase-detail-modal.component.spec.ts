import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { PurchaseDetailModalComponent } from './purchase-detail-modal.component';
import { PurchaseReadingService } from '../../../../core/purchase/purchase-reading.service';
import { PurchaseService } from '../../../../core/purchase/purchase.service';
import { CashService } from '../../../../core/cash/cash.service';
import { Purchase, PurchasePayment } from '../../../../core/purchase/models/purchase.models';

const basePurchase: Purchase = {
  id: 'pur-1', purchaseNumber: 'PED-000001', supplierId: 'sup-1', supplierName: 'Granel', purchaseDate: '2026-10-25',
  status: 'REGISTRADO', itemsTotal: 300, shippingCost: 25, totalAmount: 325, paidAmount: 0, balance: 300,
  paymentStatus: 'POR_PAGAR', consignment: false, comment: null, shippingAccountId: null, updatedBy: null, updatedAt: null, revisions: [], shippingAccountName: 'Bisa',
  deliveryType: 'EN_TIENDA', deliveryStatus: 'PENDIENTE', deliveryDate: null, createdBy: 'operator',
  createdAt: '2026-10-25T12:00:00Z', voidedBy: null, voidedAt: null, voidReason: null,
  items: [{
    id: 'it-1', productId: 'p-1', productName: 'Té verde', productCode: 'TE-1', saleUnit: 'UNIT', quantity: 30,
    unitCost: 10, subtotal: 300, previousUnitCost: 9, costUpdated: true
  }],
  payments: []
};

describe('PurchaseDetailModalComponent', () => {
  let component: PurchaseDetailModalComponent;
  let fixture: ComponentFixture<PurchaseDetailModalComponent>;
  let purchaseService: any;

  const cashSession = vi.fn();

  beforeEach(async () => {
    cashSession.mockReset();
    cashSession.mockReturnValue(of({ id: 's1', expectedCash: 1000 }));
    purchaseService = {
      getPurchaseById: vi.fn().mockReturnValue(of(basePurchase)),
      registerPayment: vi.fn().mockReturnValue(of({ ...basePurchase, paidAmount: 100, balance: 200, paymentStatus: 'A_CUENTA' })),
      updateDelivery: vi.fn().mockReturnValue(of({ ...basePurchase, deliveryType: 'TERMINAL', deliveryStatus: 'ENTREGADO', deliveryDate: '2026-10-25' })),
      voidPurchase: vi.fn().mockReturnValue(of({ ...basePurchase, status: 'ANULADO', voidReason: 'Error de carga' })),
      voidPayment: vi.fn().mockReturnValue(of(basePurchase))
    };
    await TestBed.configureTestingModule({
      imports: [PurchaseDetailModalComponent],
      providers: [
        { provide: PurchaseService, useValue: purchaseService },
        { provide: PurchaseReadingService, useValue: { getPhotoImage: vi.fn(), uploadPhoto: vi.fn() } },
        { provide: CashService, useValue: { currentSession: signal<any>(null), getCurrentSession: cashSession } }
      ]
    }).compileComponents();

    fixture = TestBed.createComponent(PurchaseDetailModalComponent);
    component = fixture.componentInstance;
    fixture.componentRef.setInput('purchaseId', 'pur-1');
    fixture.detectChanges();
  });

  it('carga el detalle y propone el saldo como monto del pago', () => {
    expect(purchaseService.getPurchaseById).toHaveBeenCalledWith('pur-1');
    expect(component.purchase()?.purchaseNumber).toBe('PED-000001');
    expect(component.paymentAmount()).toBe(300);
    expect(component.canPay()).toBe(true);
    expect(component.costChanged(basePurchase.items[0])).toBe(true);
  });

  it('COM-05: exige cuenta antes de pagar', () => {
    component.registerPayment();
    expect(component.paymentError()).toBe('Elige la cuenta o la persona que pagó.');
    expect(purchaseService.registerPayment).not.toHaveBeenCalled();
  });

  it('COM-05: registra el pago y emite el pedido actualizado', () => {
    const paid = vi.fn();
    component.updated.subscribe(paid);
    component.paymentSource.set('account:acc-1');
    component.paymentAmount.set(100);
    component.registerPayment();

    expect(purchaseService.registerPayment).toHaveBeenCalledWith('pur-1', { accountId: 'acc-1', creditorId: null, amount: 100, notes: null });
    expect(component.purchase()?.paymentStatus).toBe('A_CUENTA');
    expect(component.paymentAmount()).toBe(200);
    expect(paid).toHaveBeenCalled();
  });

  it('DEU-02: registra un pago hecho por una persona, sin nota', () => {
    component.paymentSource.set('creditor:cre-1');
    component.paymentAmount.set(200);
    component.paymentNotes.set('no se envía');
    component.registerPayment();

    expect(purchaseService.registerPayment).toHaveBeenCalledWith('pur-1', { accountId: null, creditorId: 'cre-1', amount: 200, notes: null });
  });

  it('DEU-02: muestra el origen persona y explica su anulación', () => {
    const payment: PurchasePayment = {
      id: 'pay-1', accountId: null, accountName: null, cashAccount: false, creditorId: 'cre-1', creditorName: 'Mami',
      amount: 200, paymentDate: '2026-10-25T12:00:00Z', financialTransactionId: null, status: 'ACTIVO',
      createdBy: 'operator', createdAt: '2026-10-25T12:00:00Z', voidedBy: null, voidedAt: null, voidReason: null
    };
    expect(component.sourceName(payment)).toBe('Mami (persona)');
    component.openVoid(payment);
    expect(component.voidMessage()).toContain('hecho por Mami');
  });

  it('DEU-02: el envío pagado por una persona dice de quién es', () => {
    purchaseService.getPurchaseById.mockReturnValue(of({ ...basePurchase, shippingAccountName: null,
      shippingCreditorId: 'cre-1', shippingCreditorName: 'Mami' }));
    fixture.componentRef.setInput('purchaseId', 'pur-2');
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('desde Mami (persona)');
    expect(fixture.nativeElement.textContent).not.toContain('desde Bisa');
  });

  it('CAJ-11: un pago desde Caja cargado pasada la medianoche se marca con el día de su caja', () => {
    expect(component.dayMark('2026-10-31', '2026-11-01T04:30:00Z')).toBe('Día 31/10 · cargada el 01/11 00:30');
    expect(component.dayMark('2026-10-25', '2026-10-25T12:00:00Z')).toBeNull();
  });

  it('COM-05: muestra el error del servidor', () => {
    purchaseService.registerPayment.mockReturnValue(throwError(() => ({ error: { message: 'El pago supera el saldo pendiente del pedido (Bs 300.00).' } })));
    component.paymentSource.set('account:acc-1');
    component.paymentAmount.set(500);
    component.registerPayment();
    expect(component.paymentError()).toBe('El pago supera el saldo pendiente del pedido (Bs 300.00).');
  });

  it('COM-04: un pedido pagado no ofrece registrar pagos', () => {
    component.purchase.set({ ...basePurchase, paidAmount: 300, balance: 0, paymentStatus: 'PAGADO' });
    expect(component.canPay()).toBe(false);
  });

  it('H7: el saldo pendiente va en rojo y un saldo de 0 no', () => {
    fixture.detectChanges();
    const balance = (): HTMLElement => fixture.nativeElement.querySelector('.balance');
    expect(balance().classList.contains('has-balance')).toBe(true);

    component.purchase.set({ ...basePurchase, paidAmount: 300, balance: 0, paymentStatus: 'PAGADO' });
    fixture.detectChanges();
    expect(balance().classList.contains('has-balance')).toBe(false);
  });

  it('COM-07: cambia la entrega y emite el pedido actualizado', () => {
    const updated = vi.fn();
    component.updated.subscribe(updated);
    component.startDeliveryEdit();
    expect(component.deliveryType()).toBe('EN_TIENDA');
    component.deliveryType.set('TERMINAL');
    component.deliveryStatus.set('ENTREGADO');
    component.saveDelivery();

    expect(purchaseService.updateDelivery).toHaveBeenCalledWith('pur-1',
      { deliveryType: 'TERMINAL', deliveryStatus: 'ENTREGADO', deliveryDate: null });
    expect(component.purchase()?.deliveryStatus).toBe('ENTREGADO');
    expect(component.isEditingDelivery()).toBe(false);
    expect(updated).toHaveBeenCalled();
  });

  it('COM-09: anula el pedido con motivo', () => {
    component.openVoid('PURCHASE');
    expect(component.voidTitle()).toBe('Anular pedido PED-000001');
    component.confirmVoid('Error de carga');

    expect(purchaseService.voidPurchase).toHaveBeenCalledWith('pur-1', { voidReason: 'Error de carga' });
    expect(component.purchase()?.status).toBe('ANULADO');
    expect(component.voidTarget()).toBeNull();
    expect(component.isActive()).toBe(false);
    expect(component.canPay()).toBe(false);
  });

  it('COM-09: anula un pago y muestra el error del servidor si falla', () => {
    const payment = { id: 'pay-1', amount: 100, accountName: 'Caja', status: 'ACTIVO' } as PurchasePayment;
    purchaseService.voidPayment.mockReturnValue(throwError(() => ({ error: { message: 'El pago se hizo en una caja cerrada; no se puede anular.' } })));
    component.openVoid(payment);
    expect(component.voidMessage()).toContain('Bs 100.00 desde Caja');
    component.confirmVoid('Duplicado');

    expect(purchaseService.voidPayment).toHaveBeenCalledWith('pur-1', 'pay-1', { voidReason: 'Duplicado' });
    expect(component.voidError()).toBe('El pago se hizo en una caja cerrada; no se puede anular.');
    expect(component.voidTarget()).toBe(payment);
  });
  it('COM-11 y COM-12: «Editar pedido» emite el pedido y el historial muestra los cambios', () => {
    purchaseService.getPurchaseById.mockReturnValue(of({ ...basePurchase, revisions: [{
      id: 'rev-1', reason: 'Faltó la miel', changes: 'Línea quitada: Miel · Total: Bs 320.00 → Bs 300.00',
      revisedBy: 'operator', revisedAt: '2026-10-26T15:00:00Z' }] }));
    fixture.componentRef.setInput('purchaseId', 'pur-2');
    fixture.detectChanges();
    const edited = vi.fn();
    component.edit.subscribe(edited);

    const text = document.body.textContent ?? '';
    expect(text).toContain('Historial de cambios');
    expect(text).toContain('Línea quitada: Miel');
    const button = Array.from(document.body.querySelectorAll('button'))
      .find(b => b.textContent?.includes('Editar pedido')) as HTMLButtonElement;
    button.click();
    expect(edited).toHaveBeenCalledWith(expect.objectContaining({ id: 'pur-1' }));
  });

  describe('CAJ-03: Caja sin «(caja abierta)»', () => {
    const note = (): HTMLElement | null => fixture.nativeElement.querySelector('.cash-closed-note');
    const saveButton = (): HTMLButtonElement => fixture.nativeElement.querySelector('#payment-account').closest('form').querySelector('button[type=submit]');
    const choose = (value: string): void => {
      const select: HTMLSelectElement = fixture.nativeElement.querySelector('#payment-account');
      select.value = value;
      select.dispatchEvent(new Event('change'));
      fixture.detectChanges();
    };

    beforeEach(async () => {
      fixture.componentRef.setInput('accounts', [{ id: 'acc-caja', name: 'Caja', color: '#000', cashAccount: true, qrAccount: false }, { id: 'acc-efe', name: 'Bisa', color: '#000', cashAccount: false, qrAccount: false }]);
      fixture.detectChanges();
      await fixture.whenStable();
      fixture.detectChanges();
    });

    it('la opción no dice «(caja abierta)»', () => {
      const options = Array.from<HTMLOptionElement>(fixture.nativeElement.querySelectorAll('#payment-account option')).map(o => o.textContent!.trim());
      expect(options).toEqual(['Selecciona…', 'Caja', 'Bisa']);
    });

    it('con la caja cerrada muestra la nota al elegir Caja', () => {
      cashSession.mockReturnValue(of(null));
      choose('account:acc-caja');
      expect(note()!.textContent).toContain('La caja está cerrada. Ábrala y vuelva a elegir Caja.');
      expect(saveButton().disabled).toBe(true);

      choose('account:acc-efe');
      expect(saveButton().disabled).toBe(false);
    });

    it('al volver a elegir Caja consulta otra vez y, con la caja ya abierta, activa el botón', () => {
      cashSession.mockReturnValue(of(null));
      choose('account:acc-caja');
      expect(saveButton().disabled).toBe(true);

      choose('');
      cashSession.mockReturnValue(of({ id: 's1', expectedCash: 1000 }));
      choose('account:acc-caja');
      expect(note()).toBeNull();
      expect(saveButton().disabled).toBe(false);
    });

    it('si falla la consulta no bloquea', () => {
      cashSession.mockReturnValue(throwError(() => ({ status: 0 })));
      choose('account:acc-caja');
      expect(saveButton().disabled).toBe(false);
    });

    it('sin nota con la caja abierta, con otra cuenta o si falla la consulta', () => {
      choose('account:acc-caja');
      expect(note()).toBeNull();

      choose('');
      cashSession.mockReturnValue(of(null));
      choose('account:acc-efe');
      expect(note()).toBeNull();

      choose('');
      cashSession.mockReturnValue(throwError(() => ({ status: 0 })));
      choose('account:acc-caja');
      expect(note()).toBeNull();
    });
  });

  describe('COM-22: costo por confirmar', () => {
    function showToConfirm(extra: object = {}): void {
      purchaseService.getPurchaseById.mockReturnValue(of({ ...basePurchase, costToConfirm: true, ...extra }));
      fixture.componentRef.setInput('purchaseId', 'other-id');
      fixture.detectChanges();
    }

    it('avisa que el monto es estimado y ofrece la llegada con foto o a mano', () => {
      const arrived = vi.fn();
      component.arrived.subscribe(arrived);
      fixture.componentRef.setInput('readingAvailable', true);
      showToConfirm();

      expect(fixture.nativeElement.textContent).toContain('Costo por confirmar');
      expect(fixture.nativeElement.textContent).toContain('Total líneas (estimado)');
      const buttons = fixture.nativeElement.querySelectorAll('.arrival-actions button');
      buttons[0].click();
      expect(arrived.mock.calls[0][0].withPhoto).toBe(true);
      buttons[1].click();
      expect(arrived.mock.calls[1][0].withPhoto).toBe(false);
    });

    it('CA-25: al llegar al tope solo queda a mano', () => {
      fixture.componentRef.setInput('readingAvailable', false);
      showToConfirm();
      expect(fixture.nativeElement.querySelectorAll('.arrival-actions button').length).toBe(1);
    });

    it('un pedido anulado no ofrece la llegada', () => {
      showToConfirm({ status: 'ANULADO' });
      expect(fixture.nativeElement.querySelector('.arrival-actions')).toBeNull();
    });
  });
  describe('INV-16: devoluciones al proveedor', () => {
    const withReturn: Purchase = {
      ...basePurchase, deliveryStatus: 'ENTREGADO', deliveryDate: '2026-10-25', returnedAmount: 40, balance: 260,
      items: [{ ...basePurchase.items[0], returnedQuantity: 4, bonus: false }],
      payments: [{ id: 'pay-1', accountId: null, accountName: null, cashAccount: false, creditorId: null, creditorName: null,
        amount: 20, paymentDate: '2026-10-26T12:00:00Z', financialTransactionId: null, status: 'ACTIVO', createdBy: 'ana',
        createdAt: '2026-10-26T12:00:00Z', voidedBy: null, voidedAt: null, voidReason: null, supplierCredit: true }],
      returns: [{
        id: 'ret-1', returnNumber: 'DVP-000001', amount: 40, balanceAmount: 30, creditAmount: 10, refundAmount: 0,
        refundAccountId: null, refundAccountName: null, comment: 'Vencidos', status: 'ACTIVO', createdBy: 'ana',
        createdAt: '2026-10-26T12:00:00Z', voidedBy: null, voidedAt: null, voidReason: null,
        items: [{ purchaseItemId: 'it-1', productId: 'p-1', productName: 'Té verde', productCode: 'TE-1', saleUnit: 'UNIT',
          baseQuantity: 4, amount: 40 }]
      }]
    };

    beforeEach(() => {
      purchaseService.getPurchaseById.mockReturnValue(of(withReturn));
      purchaseService.voidReturn = vi.fn().mockReturnValue(of({ ...withReturn, returnedAmount: 0 }));
      component.reload();
      fixture.detectChanges();
    });

    it('muestra lo devuelto, cómo se resolvió y el pago con saldo a favor', () => {
      const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
      expect(text).toContain('Devuelto al proveedor');
      expect(text).toContain('DVP-000001');
      expect(component.returnSummary(withReturn.returns![0])).toBe('4 u Té verde');
      expect(component.returnSettlement(withReturn.returns![0])).toBe('Bs 30.00 menos de saldo · Bs 10.00 a favor');
      expect(component.sourceName(withReturn.payments[0])).toBe('Saldo a favor (devolución)');
    });

    it('un pedido entregado ofrece «Devolver al proveedor»; uno pendiente no', () => {
      expect(component.canReturn()).toBe(true);
      component.purchase.set({ ...withReturn, deliveryStatus: 'PENDIENTE' });
      expect(component.canReturn()).toBe(false);
    });

    it('anular la devolución pide motivo y llama al servidor', () => {
      component.openVoid(withReturn.returns![0]);
      expect(component.voidTitle()).toBe('Anular devolución DVP-000001');
      expect(component.voidMessage()).toContain('El saldo a favor de Bs 10.00 deja de estar.');
      component.confirmVoid('Error');
      expect(purchaseService.voidReturn).toHaveBeenCalledWith('pur-1', 'ret-1', { voidReason: 'Error' });
      expect(component.purchase()?.returnedAmount).toBe(0);
    });
  });
});
