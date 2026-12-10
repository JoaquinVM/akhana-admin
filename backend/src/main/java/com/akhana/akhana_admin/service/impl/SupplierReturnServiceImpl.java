package com.akhana.akhana_admin.service.impl;

import com.akhana.akhana_admin.dto.PurchaseResponse;
import com.akhana.akhana_admin.dto.SupplierCreditResponse;
import com.akhana.akhana_admin.dto.SupplierReturnRequest;
import com.akhana.akhana_admin.dto.VoidPurchaseRequest;
import com.akhana.akhana_admin.exception.DuplicateResourceException;
import com.akhana.akhana_admin.exception.ResourceNotFoundException;
import com.akhana.akhana_admin.model.*;
import com.akhana.akhana_admin.repository.*;
import com.akhana.akhana_admin.service.InventoryService;
import com.akhana.akhana_admin.service.PurchaseService;
import com.akhana.akhana_admin.service.SupplierReturnService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.*;

/**
 * INV-16: a return to the supplier leaves the stock at the cost its line entered with (D6) and is worth what that part
 * of the line cost, without shipping. That amount first lowers the balance of the purchase; what was already paid is
 * settled case by case: a credit with the supplier, taken by its next purchase (D8), or money given back into an
 * account that is not Caja (D7, FIN-02). Every money operation is one transaction (RG-05).
 */
@Service
@RequiredArgsConstructor
@Transactional
public class SupplierReturnServiceImpl implements SupplierReturnService {

    static final String VOIDED_PURCHASE = "El pedido está anulado.";
    static final String HISTORICAL_PURCHASE = "El pedido es histórico (migrado de la planilla): no admite devoluciones.";
    static final String NOT_DELIVERED = "Solo se devuelve al proveedor lo que ya llegó: el pedido está pendiente.";
    static final String LINE_NOT_FOUND = "La línea no es de este pedido.";
    static final String REPEATED_LINE = "La línea de '%s' está repetida.";
    static final String QUANTITY_REQUIRED = "Escribe cuánto se devuelve de '%s'.";
    static final String TOO_MUCH = "De '%s' quedan %s por devolver en este pedido.";
    static final String EXCESS_REQUIRED = "Lo devuelto pasa en %s lo que falta pagar del pedido: elige saldo a favor o dinero devuelto.";
    static final String REFUND_ACCOUNT_REQUIRED = "Elige la cuenta donde entra el dinero devuelto.";
    static final String REFUND_NOT_CASH = "El dinero devuelto no entra a Caja: elige otra cuenta.";
    static final String REFUND_CATEGORY_MISSING = "No existe la categoría Devolución de proveedor; no se puede registrar el dinero devuelto.";
    static final String ALREADY_VOIDED = "La devolución ya está anulada.";
    static final String VOID_REASON_REQUIRED = "El motivo de anulación es obligatorio.";
    static final String CREDIT_USED = "El saldo a favor de esta devolución ya se usó en otro pedido de %s; anula antes el pago «Saldo a favor» de ese pedido.";
    static final String CLIENT_REQUEST_MISMATCH = "Esta devolución ya se registró como %s con otro contenido; revisa el pedido antes de volver a guardar.";
    static final String CLIENT_REQUEST_INDEX = "ux_supplier_returns_client_request_id";

    private static final BigDecimal ZERO_MONEY = BigDecimal.ZERO.setScale(2);

    private final PurchaseRepository purchaseRepository;
    private final SupplierReturnRepository supplierReturnRepository;
    private final SupplierRepository supplierRepository;
    private final FinancialAccountRepository financialAccountRepository;
    private final FinancialCategoryRepository financialCategoryRepository;
    private final FinancialTransactionRepository financialTransactionRepository;
    private final InventoryService inventoryService;
    private final PurchaseService purchaseService;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    // POS-18 style: its own transaction, so a retry after the unique index of the client request id runs in a new one
    @Override
    @Transactional(propagation = Propagation.SUPPORTS)
    public PurchaseResponse registerReturn(UUID purchaseId, SupplierReturnRequest request, String username) {
        return ClientRequestRetry.run(transactionTemplate, () -> record(purchaseId, request, username));
    }

    private PurchaseResponse record(UUID purchaseId, SupplierReturnRequest request, String username) {
        if (request.lines() == null || request.lines().isEmpty()) {
            throw new IllegalArgumentException("Elige qué se devuelve al proveedor.");
        }
        Optional<PurchaseResponse> replayed = replayed(purchaseId, request);
        if (replayed.isPresent()) {
            return replayed.get();
        }
        // Lock order: purchase, then the supplier and the account, then the stock last (T-14)
        Purchase purchase = lockPurchase(purchaseId);
        if (purchase.getStatus() == PurchaseStatus.ANULADO) {
            throw new IllegalStateException(VOIDED_PURCHASE);
        }
        if (purchase.isHistorical()) {
            throw new IllegalStateException(HISTORICAL_PURCHASE);
        }
        if (purchase.getDeliveryStatus() != DeliveryStatus.ENTREGADO) {
            throw new IllegalArgumentException(NOT_DELIVERED);
        }

        Map<UUID, PurchaseItem> lines = new LinkedHashMap<>();
        purchase.getItems().stream().filter(item -> !item.isRemoved()).forEach(item -> lines.put(item.getId(), item));
        Set<UUID> seen = new HashSet<>();
        List<SupplierReturnItem> items = new ArrayList<>();
        BigDecimal amount = ZERO_MONEY;
        for (SupplierReturnRequest.Line requested : request.lines()) {
            PurchaseItem line = lines.get(requested.purchaseItemId());
            if (line == null) {
                throw new IllegalArgumentException(LINE_NOT_FOUND);
            }
            if (!seen.add(line.getId())) {
                throw new IllegalArgumentException(String.format(REPEATED_LINE, line.getProductName()));
            }
            Product product = line.getProduct();
            if (requested.quantity() == null) {
                throw new IllegalArgumentException(String.format(QUANTITY_REQUIRED, line.getProductName()));
            }
            BigDecimal quantity = SaleServiceImpl.normalizeQuantity(requested.quantity(), line.getProductName(),
                product.getSaleUnit());
            BigDecimal lineBase = InventoryServiceImpl.baseQuantityOf(line.getBaseQuantity(), line.getQuantity())
                .setScale(3, RoundingMode.HALF_UP);
            BigDecimal returned = PurchaseResponse.returnedOf(purchase, line);
            BigDecimal available = lineBase.subtract(returned);
            if (quantity.compareTo(available) > 0) {
                throw new IllegalArgumentException(String.format(TOO_MUCH, line.getProductName(),
                    InventoryServiceImpl.quantityText(available.max(BigDecimal.ZERO), product.getSaleUnit())));
            }
            items.add(SupplierReturnItem.builder()
                .purchaseItem(line)
                .product(product)
                .productName(line.getProductName())
                .productCode(line.getProductCode())
                .baseQuantity(quantity)
                .amount(lineAmount(purchase, line, lineBase, quantity, available))
                .build());
            amount = amount.add(items.get(items.size() - 1).getAmount());
        }

        // INV-16: first what is still owed; only what was already paid is settled as a credit or as money
        BigDecimal toBalance = amount.min(purchase.getBalance());
        BigDecimal excess = amount.subtract(toBalance);
        BigDecimal credit = ZERO_MONEY;
        BigDecimal refund = ZERO_MONEY;
        FinancialAccount refundAccount = null;
        FinancialCategory refundCategory = null;
        if (excess.signum() > 0) {
            if (request.excess() == null) {
                throw new IllegalArgumentException(String.format(EXCESS_REQUIRED, StoreFormat.money(excess)));
            }
            if (request.excess() == SupplierReturnRequest.Excess.CREDIT) {
                credit = excess;
            } else {
                if (request.refundAccountId() == null) {
                    throw new IllegalArgumentException(REFUND_ACCOUNT_REQUIRED);
                }
                // D7, FIN-02: Caja only receives sales, adjustments, transfers and collections
                if (financialAccountRepository.existsByIdAndIsCashAccountTrue(request.refundAccountId())) {
                    throw new IllegalArgumentException(REFUND_NOT_CASH);
                }
                refundCategory = financialCategoryRepository
                    .findBySystemKeyAndDeletedAtIsNull(FinancialCategorySystemKey.SUPPLIER_REFUND)
                    .orElseThrow(() -> new IllegalStateException(REFUND_CATEGORY_MISSING));
                refundAccount = financialAccountRepository.findActiveByIdForUpdate(request.refundAccountId())
                    .orElseThrow(() -> new ResourceNotFoundException("Cuenta no encontrada con ID: " + request.refundAccountId()));
                refund = excess;
            }
        }

        Instant now = Instant.now(clock);
        String comment = request.comment() != null && !request.comment().isBlank() ? request.comment().trim() : null;
        SupplierReturn ret = SupplierReturn.builder()
            .returnNumber(String.format("DVP-%06d", supplierReturnRepository.nextReturnNumber()))
            .clientRequestId(request.clientRequestId())
            .purchase(purchase)
            .supplier(purchase.getSupplier())
            .amount(amount)
            .balanceAmount(toBalance)
            .creditAmount(credit)
            .refundAmount(refund)
            .refundAccount(refundAccount)
            .comment(comment)
            .status(PurchasePaymentRecordStatus.ACTIVO)
            .createdBy(username)
            .createdAt(now)
            .build();
        items.forEach(item -> item.setSupplierReturn(ret));
        ret.setItems(items);
        supplierReturnRepository.save(ret);
        try {
            supplierReturnRepository.flush();
        } catch (DataIntegrityViolationException e) {
            throw ClientRequestRetry.translate(e, CLIENT_REQUEST_INDEX);
        }

        purchase.getSupplierReturns().add(ret);
        purchase.setReturnedAmount(purchase.getReturnedAmount().add(toBalance));
        purchase.setUpdatedBy(username);
        purchase.setUpdatedAt(now);
        purchaseRepository.save(purchase);

        if (refundAccount != null) {
            refundAccount.setCurrentBalance(refundAccount.getCurrentBalance().add(refund));
            financialAccountRepository.save(refundAccount);
            financialTransactionRepository.save(FinancialTransaction.builder()
                .type(FinancialTransactionType.INGRESO_MANUAL)
                .sourceAccount(refundAccount)
                .category(refundCategory)
                .amount(refund)
                .transactionDate(now)
                .operationDate(StoreFormat.storeDay(now))
                .description("Devolución " + ret.getReturnNumber() + " del pedido " + purchase.getPurchaseNumber())
                .notes(comment)
                .status(FinancialTransactionStatus.ACTIVO)
                // Not linked to the purchase: its movements are its payments and shipping (P-24); this one is the return's
                .supplierReturnId(ret.getId())
                .createdBy(username)
                .createdAt(now)
                .build());
        }

        // INV-16: out of the stock at the cost of its line, locked last (T-14)
        inventoryService.recordSupplierReturn(ret, username);
        return purchaseService.getPurchaseById(purchaseId);
    }

    /**
     * What this part of the line cost: its share of the subtotal, to the cent. The return that takes the last units
     * of the line takes what is left of its subtotal, so partial returns add up to the line exactly.
     */
    private static BigDecimal lineAmount(Purchase purchase, PurchaseItem line, BigDecimal lineBase, BigDecimal quantity,
                                         BigDecimal available) {
        if (line.getSubtotal().signum() == 0 || lineBase.signum() == 0) {
            return ZERO_MONEY;
        }
        if (quantity.compareTo(available) == 0) {
            BigDecimal before = purchase.getSupplierReturns().stream()
                .filter(SupplierReturn::isActive)
                .flatMap(r -> r.getItems().stream())
                .filter(i -> i.getPurchaseItem().getId().equals(line.getId()))
                .map(SupplierReturnItem::getAmount)
                .reduce(ZERO_MONEY, BigDecimal::add);
            return line.getSubtotal().subtract(before).max(ZERO_MONEY);
        }
        return line.getSubtotal().multiply(quantity).divide(lineBase, 2, RoundingMode.HALF_UP);
    }

    // The same return sent again: the same purchase, amount and number of lines get it back; anything else is rejected
    private Optional<PurchaseResponse> replayed(UUID purchaseId, SupplierReturnRequest request) {
        if (request.clientRequestId() == null) {
            return Optional.empty();
        }
        Optional<SupplierReturn> existing = supplierReturnRepository.findByClientRequestId(request.clientRequestId());
        if (existing.isEmpty()) {
            return Optional.empty();
        }
        SupplierReturn ret = existing.get();
        if (!ret.getPurchase().getId().equals(purchaseId) || ret.getItems().size() != request.lines().size()) {
            throw new DuplicateResourceException(String.format(CLIENT_REQUEST_MISMATCH, ret.getReturnNumber()));
        }
        return Optional.of(purchaseService.getPurchaseById(purchaseId));
    }

    @Override
    public PurchaseResponse voidReturn(UUID purchaseId, UUID returnId, VoidPurchaseRequest request, String username) {
        if (request == null || request.voidReason() == null || request.voidReason().isBlank()) {
            throw new IllegalArgumentException(VOID_REASON_REQUIRED);
        }
        String reason = request.voidReason().trim();
        Purchase purchase = lockPurchase(purchaseId);
        SupplierReturn ret = purchase.getSupplierReturns().stream()
            .filter(r -> r.getId().equals(returnId))
            .findFirst()
            .orElseThrow(() -> new ResourceNotFoundException("Devolución no encontrada con ID: " + returnId));
        if (!ret.isActive()) {
            throw new IllegalStateException(ALREADY_VOIDED);
        }
        // The credit it left may already pay another purchase: the supplier is locked so nobody takes it meanwhile
        if (ret.getCreditAmount().signum() > 0) {
            Supplier supplier = supplierRepository.findByIdForUpdate(ret.getSupplier().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Proveedor no encontrado."));
            if (creditOf(supplier.getId()).compareTo(ret.getCreditAmount()) < 0) {
                throw new IllegalStateException(String.format(CREDIT_USED, supplier.getName()));
            }
        }
        Instant now = Instant.now(clock);
        if (ret.getRefundAmount().signum() > 0) {
            FinancialTransaction tx = financialTransactionRepository.findBySupplierReturnId(ret.getId())
                .orElseThrow(() -> new IllegalStateException("No se encontró el movimiento del dinero devuelto."));
            if (tx.getStatus() == FinancialTransactionStatus.ACTIVO) {
                FinancialAccount account = financialAccountRepository
                    .findAllByIdForUpdate(Set.of(tx.getSourceAccount().getId())).get(0);
                // FIN-06: taking the money back out never leaves the account below 0
                FinancialTransactionServiceImpl.requireBalanceFor(account, tx.getAmount());
                account.setCurrentBalance(account.getCurrentBalance().subtract(tx.getAmount()));
                financialAccountRepository.save(account);
                tx.setStatus(FinancialTransactionStatus.ANULADO);
                tx.setVoidedBy(username);
                tx.setVoidedAt(now);
                tx.setVoidReason(reason);
                financialTransactionRepository.save(tx);
            }
        }
        purchase.setReturnedAmount(purchase.getReturnedAmount().subtract(ret.getBalanceAmount()));
        purchase.setUpdatedBy(username);
        purchase.setUpdatedAt(now);
        ret.setStatus(PurchasePaymentRecordStatus.ANULADO);
        ret.setVoidedBy(username);
        ret.setVoidedAt(now);
        ret.setVoidReason(reason);
        supplierReturnRepository.save(ret);
        purchaseRepository.save(purchase);
        // RG-03: what left the stock comes back at the value it left with
        inventoryService.reverseSupplierReturn(ret, reason, username);
        return purchaseService.getPurchaseById(purchaseId);
    }

    @Override
    @Transactional(readOnly = true)
    public SupplierCreditResponse getCredit(UUID supplierId) {
        return new SupplierCreditResponse(supplierId, creditOf(supplierId));
    }

    /** INV-16: what active returns left with the supplier minus what active payments already took. */
    private BigDecimal creditOf(UUID supplierId) {
        BigDecimal credit = supplierReturnRepository.sumActiveCredit(supplierId)
            .subtract(supplierReturnRepository.sumCreditUsed(supplierId));
        return credit.signum() > 0 ? credit.setScale(2, RoundingMode.HALF_UP) : ZERO_MONEY;
    }

    private Purchase lockPurchase(UUID purchaseId) {
        return purchaseRepository.findByIdForUpdate(purchaseId)
            .orElseThrow(() -> new ResourceNotFoundException("Pedido no encontrado con ID: " + purchaseId));
    }
}
