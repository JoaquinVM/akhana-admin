package com.akhana.akhana_admin.service.impl;

import com.akhana.akhana_admin.dto.CustomerReturnRequest;
import com.akhana.akhana_admin.dto.CustomerReturnResponse;
import com.akhana.akhana_admin.dto.VoidFinancialTransactionRequest;
import com.akhana.akhana_admin.exception.DuplicateResourceException;
import com.akhana.akhana_admin.exception.ResourceNotFoundException;
import com.akhana.akhana_admin.model.*;
import com.akhana.akhana_admin.repository.*;
import com.akhana.akhana_admin.service.CustomerReturnService;
import com.akhana.akhana_admin.service.InventoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * INV-13: a customer return at the POS (P-09). The money leaves Caja in cash, as a «Devolución» expense of the open
 * session (it lowers the expected cash, CAJ-03), and subtracts from that day's sales in «Ventas por día». The product
 * goes back to sale at the average of the moment or is waste (D5). Every money operation is one transaction (RG-05).
 */
@Service
@RequiredArgsConstructor
@Transactional
public class CustomerReturnServiceImpl implements CustomerReturnService {

    static final String SESSION_REQUIRED = "Abre la caja para registrar una devolución.";
    static final String PRODUCT_DELETED = "El producto '%s' está eliminado.";
    static final String PRODUCT_SPECIAL = "'%s' es un producto especial: su devolución no se registra aquí.";
    static final String CATEGORY_MISSING = "No existe la categoría Devolución; no se puede registrar la devolución.";
    static final String CASH_ACCOUNT_MISSING = "No se encontró la cuenta Caja en el sistema.";
    static final String ALREADY_VOIDED = "La devolución ya está anulada.";
    static final String CLOSED_SESSION = "La devolución es de una caja cerrada; no se puede anular.";
    static final String VOID_REASON_REQUIRED = "El motivo de anulación es obligatorio.";
    static final String CLIENT_REQUEST_MISMATCH = "Esta devolución ya se registró como %s con otro contenido; revisa las devoluciones de la caja antes de volver a guardar.";
    static final String CLIENT_REQUEST_INDEX = "ux_customer_returns_client_request_id";

    private final CustomerReturnRepository customerReturnRepository;
    private final ProductRepository productRepository;
    private final CashSessionRepository cashSessionRepository;
    private final FinancialAccountRepository financialAccountRepository;
    private final FinancialCategoryRepository financialCategoryRepository;
    private final FinancialTransactionRepository financialTransactionRepository;
    private final ExpectedCashCalculator expectedCashCalculator;
    private final InventoryService inventoryService;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    // POS-18 style: its own transaction, so a retry after the unique index of the client request id runs in a new one
    @Override
    @Transactional(propagation = Propagation.SUPPORTS)
    public CustomerReturnResponse registerReturn(CustomerReturnRequest request, String username) {
        return ClientRequestRetry.run(transactionTemplate, () -> record(request, username));
    }

    private CustomerReturnResponse record(CustomerReturnRequest request, String username) {
        if (request.productId() == null) {
            throw new IllegalArgumentException("Elige el producto que se devuelve.");
        }
        if (request.restock() == null) {
            throw new IllegalArgumentException("Elige si el producto vuelve a la venta o es merma.");
        }
        BigDecimal amount = FinancialTransactionServiceImpl.normalizeAmount(request.amount());
        Optional<CustomerReturnResponse> replayed = replayed(request, amount);
        if (replayed.isPresent()) {
            return replayed.get();
        }
        Product product = productRepository.findById(request.productId())
            .orElseThrow(() -> new ResourceNotFoundException("Producto no encontrado con ID: " + request.productId()));
        if (product.getStatus() == ProductStatus.ELIMINADO) {
            throw new IllegalArgumentException(String.format(PRODUCT_DELETED, product.getName()));
        }
        if (product.isSpecial()) {
            throw new IllegalArgumentException(String.format(PRODUCT_SPECIAL, product.getName()));
        }
        if (request.quantity() == null) {
            throw new IllegalArgumentException("Escribe la cantidad que se devuelve.");
        }
        BigDecimal quantity = SaleServiceImpl.normalizeQuantity(request.quantity(), product.getName(), product.getSaleUnit());
        FinancialCategory category = financialCategoryRepository
            .findBySystemKeyAndDeletedAtIsNull(FinancialCategorySystemKey.CUSTOMER_RETURN)
            .orElseThrow(() -> new IllegalStateException(CATEGORY_MISSING));

        // Lock order: the open session, then the Caja account, then the stock last (T-14)
        CashSession session = cashSessionRepository.findByStatusForUpdate(CashSessionStatus.ABIERTA)
            .orElseThrow(() -> new IllegalStateException(SESSION_REQUIRED));
        FinancialAccount caja = lockCash();

        Instant now = Instant.now(clock);
        String comment = request.comment() != null && !request.comment().isBlank() ? request.comment().trim() : null;
        CustomerReturn ret = customerReturnRepository.save(CustomerReturn.builder()
            .returnNumber(String.format("DEV-%06d", customerReturnRepository.nextReturnNumber()))
            .clientRequestId(request.clientRequestId())
            .cashSessionId(session.getId())
            .operationDate(session.getOperationDate())
            .product(product)
            .productName(product.getName())
            .productCode(product.getCode())
            .quantity(quantity)
            .amount(amount)
            .restock(request.restock())
            .comment(comment)
            .status(PurchasePaymentRecordStatus.ACTIVO)
            .createdBy(username)
            .createdAt(now)
            .build());
        try {
            customerReturnRepository.flush();
        } catch (DataIntegrityViolationException e) {
            throw ClientRequestRetry.translate(e, CLIENT_REQUEST_INDEX);
        }

        // CAJ-03: cash out of the drawer; more than the expected cash is warned on the screen, never blocked
        caja.setCurrentBalance(caja.getCurrentBalance().subtract(amount));
        financialAccountRepository.save(caja);
        financialTransactionRepository.save(FinancialTransaction.builder()
            .type(FinancialTransactionType.GASTO_MANUAL)
            .sourceAccount(caja)
            .category(category)
            .amount(amount)
            .transactionDate(now)
            // CAJ-11: it counts for the day of the session
            .operationDate(session.getOperationDate())
            .description("Devolución " + ret.getReturnNumber() + " · " + product.getName())
            .notes(comment)
            .status(FinancialTransactionStatus.ACTIVO)
            .cashSessionId(session.getId())
            .customerReturnId(ret.getId())
            .createdBy(username)
            .createdAt(now)
            .build());
        financialTransactionRepository.flush();
        expectedCashCalculator.refresh(session);
        cashSessionRepository.save(session);

        inventoryService.recordCustomerReturn(ret, username);
        return CustomerReturnResponse.fromEntity(ret);
    }

    // The same return sent again gets itself back; with another product or amount it is rejected
    private Optional<CustomerReturnResponse> replayed(CustomerReturnRequest request, BigDecimal amount) {
        if (request.clientRequestId() == null) {
            return Optional.empty();
        }
        Optional<CustomerReturn> existing = customerReturnRepository.findByClientRequestId(request.clientRequestId());
        if (existing.isEmpty()) {
            return Optional.empty();
        }
        CustomerReturn ret = existing.get();
        if (!ret.getProduct().getId().equals(request.productId()) || ret.getAmount().compareTo(amount) != 0) {
            throw new DuplicateResourceException(String.format(CLIENT_REQUEST_MISMATCH, ret.getReturnNumber()));
        }
        return Optional.of(CustomerReturnResponse.fromEntity(ret));
    }

    @Override
    public CustomerReturnResponse voidReturn(UUID returnId, VoidFinancialTransactionRequest request, String username) {
        if (request == null || request.getVoidReason() == null || request.getVoidReason().isBlank()) {
            throw new IllegalArgumentException(VOID_REASON_REQUIRED);
        }
        String reason = request.getVoidReason().trim();
        CustomerReturn found = customerReturnRepository.findById(returnId)
            .orElseThrow(() -> new ResourceNotFoundException("Devolución no encontrada con ID: " + returnId));
        // POS-07: only while its session is open; lock order: session, the return, the Caja account, the stock (T-14)
        CashSession session = cashSessionRepository.findByIdForUpdate(found.getCashSessionId())
            .filter(s -> s.getStatus() == CashSessionStatus.ABIERTA)
            .orElseThrow(() -> new IllegalStateException(CLOSED_SESSION));
        CustomerReturn ret = customerReturnRepository.findByIdForUpdate(returnId).orElseThrow();
        if (!ret.isActive()) {
            throw new IllegalStateException(ALREADY_VOIDED);
        }
        FinancialAccount caja = lockCash();
        Instant now = Instant.now(clock);
        financialTransactionRepository.findByCustomerReturnId(ret.getId())
            .filter(tx -> tx.getStatus() == FinancialTransactionStatus.ACTIVO)
            .ifPresent(tx -> {
                caja.setCurrentBalance(caja.getCurrentBalance().add(tx.getAmount()));
                financialAccountRepository.save(caja);
                tx.setStatus(FinancialTransactionStatus.ANULADO);
                tx.setVoidedBy(username);
                tx.setVoidedAt(now);
                tx.setVoidReason(reason);
                financialTransactionRepository.save(tx);
            });
        ret.setStatus(PurchasePaymentRecordStatus.ANULADO);
        ret.setVoidedBy(username);
        ret.setVoidedAt(now);
        ret.setVoidReason(reason);
        customerReturnRepository.save(ret);
        financialTransactionRepository.flush();
        expectedCashCalculator.refresh(session);
        cashSessionRepository.save(session);
        // RG-03: what came back into the stock leaves again at the value it came with
        inventoryService.reverseCustomerReturn(ret, reason, username);
        return CustomerReturnResponse.fromEntity(ret);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CustomerReturnResponse> getSessionReturns(UUID cashSessionId) {
        return customerReturnRepository.findBySession(cashSessionId).stream()
            .map(CustomerReturnResponse::fromEntity)
            .toList();
    }

    private FinancialAccount lockCash() {
        FinancialAccount caja = financialAccountRepository.findByIsCashAccountTrue()
            .orElseThrow(() -> new IllegalStateException(CASH_ACCOUNT_MISSING));
        return financialAccountRepository.findAllByIdForUpdate(Set.of(caja.getId())).get(0);
    }
}
