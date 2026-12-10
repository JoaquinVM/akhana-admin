package com.akhana.akhana_admin.service.impl;

import com.akhana.akhana_admin.dto.*;
import com.akhana.akhana_admin.exception.DuplicateResourceException;
import com.akhana.akhana_admin.exception.ResourceNotFoundException;
import com.akhana.akhana_admin.model.*;
import com.akhana.akhana_admin.repository.*;
import com.akhana.akhana_admin.service.InventoryService;
import com.akhana.akhana_admin.service.ProductPresentationService;
import com.akhana.akhana_admin.service.PurchaseService;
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
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional
public class PurchaseServiceImpl implements PurchaseService {


    static final String COST_SCALE = "El costo unitario de '%s' admite hasta 2 decimales.";
    static final String NO_ITEMS = "El pedido debe tener al menos una línea.";
    static final String FUTURE_DATE = "La fecha del pedido no puede ser futura.";
    static final String SHIPPING_SOURCE_REQUIRED = "Elige una cuenta o una persona como origen del envío.";
    static final String SHIPPING_CATEGORY_MISSING = "No existe la categoría Transporte; no se puede registrar el envío.";
    static final String PAYMENT_CATEGORY_MISSING = "No existe la categoría Pedido; no se puede registrar el pago.";
    static final String CASH_SESSION_REQUIRED = "Los movimientos de la cuenta Caja requieren una caja abierta.";
    static final String VOIDED_PURCHASE = "El pedido está anulado.";
    static final String ALREADY_VOIDED_PURCHASE = "El pedido ya está anulado.";
    static final String ALREADY_VOIDED_PAYMENT = "El pago ya está anulado.";
    static final String VOID_REASON_REQUIRED = "El motivo de anulación es obligatorio.";
    static final String CLOSED_SESSION_PAYMENT = "El pago se hizo en una caja cerrada; no se puede anular.";
    static final String CLOSED_SESSION_PURCHASE = "El pedido tiene movimientos de una caja cerrada; no se puede anular.";
    static final String FUTURE_DELIVERY_DATE = "La fecha de entrega no puede ser futura.";
    static final String DELIVERY_BEFORE_PURCHASE = "La fecha de entrega no puede ser anterior a la fecha del pedido.";
    static final String PAYMENT_SOURCE_REQUIRED = "Elige una cuenta o una persona como origen del pago.";
    static final String EDIT_REASON_REQUIRED = "El motivo del cambio es obligatorio.";
    static final String NO_CHANGES = "No hay cambios para guardar.";
    static final String LINE_PRODUCT_CHANGED = "No se cambia el producto de una línea: quítala y agrega otra.";
    static final String REPEATED_LINE = "La línea de '%s' está repetida.";
    static final String TOTAL_BELOW_PAID = "El total del pedido (%s) no puede ser menor a lo pagado (%s); anula primero el pago.";
    static final String CLOSED_SESSION_SHIPPING = "El envío se pagó en una caja cerrada; no se puede cambiar.";
    static final String PAYMENT_REPAID = "Ya se devolvió a %s parte de este pago; anula primero la devolución.";
    static final String SHIPPING_REPAID = "Ya se devolvió a %s parte de este envío; anula primero la devolución.";
    static final String ARRIVAL_REASON = "Llegó la mercadería";
    public static final String ARRIVAL_NOT_DELIVERED = "Cuando llega la mercadería, el pedido queda entregado.";
    public static final String ARRIVAL_READING_NOT_PHOTO = "Los precios reales se leen de una foto, no de un texto.";
    public static final String TEXT_STAYS_PENDING = "Un pedido desde texto queda con entrega pendiente hasta que llegue la mercadería.";
    public static final String READING_ONLY_ON_ARRIVAL = "Una lectura solo se usa al registrar un pedido o cuando llega la mercadería.";
    static final String CLIENT_REQUEST_MISMATCH = "Este pedido ya se registró como %s con otro contenido; revisa la lista de pedidos antes de volver a guardar.";
    static final String CLIENT_REQUEST_INDEX = "ux_purchases_client_request_id";
    public static final String READING_NOT_USABLE = "Esta lectura ya no se puede usar. Vuelve a leer el texto o la foto.";
    static final String BONUS_COST = "La bonificación de '%s' no tiene costo: su costo unitario es Bs 0.00.";
    static final String LINE_BONUS_CHANGED = "Una línea no pasa de pagada a bonificación ni al revés: quítala y agrega otra.";
    static final String HAS_RETURNS = "El pedido tiene devoluciones al proveedor; anúlalas primero.";
    static final String RETURNS_STAY_DELIVERED = "El pedido tiene devoluciones al proveedor: no vuelve a pendiente; anúlalas primero.";
    static final String RETURNS_KEEP_SUPPLIER = "El pedido tiene devoluciones o usó saldo a favor de %s: no cambia de proveedor.";
    static final String LINE_BELOW_RETURNED = "La línea de '%s' no puede quedar con menos de lo devuelto al proveedor (%s).";
    static final String LINE_RETURNED_REMOVED = "La línea de '%s' tiene devoluciones al proveedor: no se quita; anúlalas primero.";
    static final String OWED_BELOW_PAID = "Lo que se debe del pedido, %s después de las devoluciones, no puede ser menor a lo pagado (%s); anula primero el pago.";

    private final PurchaseRepository purchaseRepository;
    private final SupplierRepository supplierRepository;
    private final ProductRepository productRepository;
    private final ProductPriceChangeRepository productPriceChangeRepository;
    private final CashSessionRepository cashSessionRepository;
    private final FinancialAccountRepository financialAccountRepository;
    private final FinancialCategoryRepository financialCategoryRepository;
    private final FinancialTransactionRepository financialTransactionRepository;
    private final ExpectedCashCalculator expectedCashCalculator;
    private final CreditorRepository creditorRepository;
    private final PurchaseReadingRepository purchaseReadingRepository;
    private final PurchasePhotoRepository purchasePhotoRepository;
    private final PurchaseShippingChargeRepository purchaseShippingChargeRepository;
    private final CreditorRepaymentItemRepository creditorRepaymentItemRepository;
    private final ProductPresentationService presentationService;
    private final TransactionTemplate transactionTemplate;
    private final InventoryService inventoryService;
    private final SupplierReturnRepository supplierReturnRepository;
    // The store's clock (America/La_Paz): decides today, the month and the day a movement counts for
    private final Clock clock;

    /** Product cost and price change confirmed on a purchase line (COM-03), applied after the purchase is saved. */
    /**
     * COM-03 with INV-07: a confirmed cost alert. The product keeps the supplier's price per base unit as its last
     * purchase price and, as its last cost, that price placed in the store: with the line's part of the shipping. The
     * suggested price was computed with that cost.
     */
    private static final class CostUpdate {
        private final Product product;
        private final BigDecimal supplierCost;
        private final BigDecimal newSellPrice;
        private PurchaseItem line;
        private BigDecimal newCost;

        CostUpdate(Product product, BigDecimal supplierCost, BigDecimal newSellPrice) {
            this.product = product;
            this.supplierCost = supplierCost;
            this.newSellPrice = newSellPrice;
        }

        Product product() {
            return product;
        }

        BigDecimal newCost() {
            return newCost;
        }

        BigDecimal newSellPrice() {
            return newSellPrice;
        }
    }

    // INV-18: the instant it becomes delivered, kept while it stays so and cleared when it goes back to pending
    private static void markDelivered(Purchase purchase, boolean wasDelivered, DeliveryStatus status, Instant now) {
        if (status != DeliveryStatus.ENTREGADO) {
            purchase.setDeliveredAt(null);
        } else if (!wasDelivered) {
            purchase.setDeliveredAt(now);
        }
    }

    // INV-07: the cost of one base unit of the line placed in the store: its subtotal and its part of the shipping
    private static void placeInStore(List<CostUpdate> updates, List<PurchaseItem> activeLines, BigDecimal shippingCost) {
        if (updates.isEmpty()) {
            return;
        }
        Map<PurchaseItem, BigDecimal> shares = InventoryServiceImpl.shippingShares(activeLines, shippingCost);
        for (CostUpdate update : updates) {
            PurchaseItem line = update.line;
            BigDecimal baseQuantity = line.getBaseQuantity() != null ? line.getBaseQuantity() : line.getQuantity();
            update.newCost = line.getSubtotal().add(shares.getOrDefault(line, BigDecimal.ZERO))
                .divide(baseQuantity, 2, RoundingMode.HALF_UP);
        }
    }

    /** Locked cash session (only for Caja) and account that pay a movement. */
    private record Payer(FinancialAccount account, CashSession session) {}

    /** Validated quantity, cost and subtotal of a purchase line (COM-02). */
    // COM-29: with a package, quantity is packs, unitCost the cost of one package and baseUnitCost that of one base
    // unit, the one compared with the product cost (COM-03); without it, baseUnitCost is unitCost
    private record LineValues(BigDecimal quantity, BigDecimal unitCost, BigDecimal subtotal, ProductPresentation presentation,
                              String presentationName, BigDecimal presentationBaseQuantity, BigDecimal baseUnitCost) {

        BigDecimal baseQuantity() {
            return presentationBaseQuantity == null ? null
                : quantity.multiply(presentationBaseQuantity).setScale(3, RoundingMode.HALF_UP);
        }

        void applyTo(PurchaseItem item) {
            item.setQuantity(quantity);
            item.setUnitCost(unitCost);
            item.setSubtotal(subtotal);
            item.setPresentation(presentation);
            item.setPresentationName(presentationName);
            item.setPresentationBaseQuantity(presentationBaseQuantity);
            item.setBaseQuantity(baseQuantity());
        }
    }

    /** Validated delivery of a purchase (COM-07). */
    private record Delivery(DeliveryType type, DeliveryStatus status, LocalDate date) {}

    @Override
    @Transactional(readOnly = true)
    public List<PurchaseResponse> getPurchases(UUID supplierId, PurchaseStatus status, PurchasePaymentStatus paymentStatus,
                                               DeliveryStatus deliveryStatus, String search) {
        String term = search != null && !search.isBlank() ? search.trim() : null;
        return purchaseRepository.search(supplierId, term).stream()
            .filter(p -> status == null || p.getStatus() == status)
            // A voided purchase has no payment status to filter by
            .filter(p -> paymentStatus == null
                || (p.getStatus() == PurchaseStatus.REGISTRADO && p.getPaymentStatus() == paymentStatus))
            .filter(p -> deliveryStatus == null || p.getDeliveryStatus() == deliveryStatus)
            .map(PurchaseResponse::summary)
            .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public PayablesResponse getPayables(UUID supplierId) {
        Map<UUID, List<Purchase>> bySupplier = new LinkedHashMap<>();
        for (Purchase purchase : purchaseRepository.findPayables(supplierId)) {
            bySupplier.computeIfAbsent(purchase.getSupplier().getId(), id -> new ArrayList<>()).add(purchase);
        }
        BigDecimal total = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        List<PayablesResponse.SupplierPayables> suppliers = new ArrayList<>();
        for (List<Purchase> purchases : bySupplier.values()) {
            BigDecimal balance = purchases.stream()
                .map(Purchase::getBalance)
                .reduce(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP), BigDecimal::add);
            Supplier supplier = purchases.get(0).getSupplier();
            suppliers.add(new PayablesResponse.SupplierPayables(supplier.getId(), supplier.getName(), balance,
                purchases.stream().map(PurchaseResponse::summary).toList()));
            total = total.add(balance);
        }
        return new PayablesResponse(total, suppliers);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PurchaseDraftResponse.PendingPurchase> getPendingDelivery(UUID supplierId) {
        return purchaseRepository.findPendingDelivery(supplierId).stream()
            .map(PurchaseDraftResponse.PendingPurchase::from)
            .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public PurchaseResponse getPurchaseById(UUID id) {
        Purchase purchase = purchaseRepository.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("Pedido no encontrado con ID: " + id));
        // The shipping was paid by an account (its Transporte expense, P-24) or by a person (DEU-02): after an edit the
        // active one, or the last one when the purchase is voided (COM-12)
        List<FinancialTransaction> shipping = shippingExpenses(purchase);
        List<PurchaseShippingCharge> charges = purchaseShippingChargeRepository.findByPurchaseId(id);
        Optional<FinancialTransaction> activeTx = shipping.stream()
            .filter(tx -> tx.getStatus() == FinancialTransactionStatus.ACTIVO)
            .reduce((first, second) -> second);
        Optional<PurchaseShippingCharge> activeCharge = charges.stream()
            .filter(c -> c.getStatus() == PurchasePaymentRecordStatus.ACTIVO)
            .reduce((first, second) -> second);
        FinancialAccount shippingAccount = null;
        Creditor shippingCreditor = null;
        if (activeTx.isPresent()) {
            shippingAccount = activeTx.get().getSourceAccount();
        } else if (activeCharge.isPresent()) {
            shippingCreditor = activeCharge.get().getCreditor();
        } else {
            FinancialTransaction lastTx = shipping.isEmpty() ? null : shipping.get(shipping.size() - 1);
            PurchaseShippingCharge lastCharge = charges.isEmpty() ? null : charges.get(charges.size() - 1);
            if (lastCharge != null && (lastTx == null || lastCharge.getChargeDate().isAfter(lastTx.getTransactionDate()))) {
                shippingCreditor = lastCharge.getCreditor();
            } else if (lastTx != null) {
                shippingAccount = lastTx.getSourceAccount();
            }
        }
        UUID photoId = purchasePhotoRepository.findByPurchaseIdAndActiveTrue(id).map(PurchasePhoto::getId).orElse(null);
        return PurchaseResponse.detail(purchase, shippingAccount, shippingCreditor, photoId);
    }

    // COM-27: its own transaction, so a retry after the unique index of the client request id can run in a new one
    @Override
    @Transactional(propagation = Propagation.SUPPORTS)
    public PurchaseResponse registerPurchase(PurchaseRequest request, String username) {
        return ClientRequestRetry.run(transactionTemplate, () -> recordPurchase(request, false, username));
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS)
    public PurchaseResponse registerEstimatedPurchase(PurchaseRequest request, String username) {
        return ClientRequestRetry.run(transactionTemplate, () -> recordPurchase(request, true, username));
    }

    private PurchaseResponse recordPurchase(PurchaseRequest request, boolean estimatedCosts, String username) {
        if (request.items() == null || request.items().isEmpty()) {
            throw new IllegalArgumentException(NO_ITEMS);
        }
        // COM-27: a repeated id gets its purchase back, without new movements; with other content it is rejected.
        // Checked first: on a retry the reading is already used by that purchase
        Optional<PurchaseResponse> replayed = replayedPurchase(request);
        if (replayed.isPresent()) {
            return replayed.get();
        }
        Supplier supplier = supplierRepository.findById(request.supplierId())
            .orElseThrow(() -> new ResourceNotFoundException("Proveedor no encontrado con ID: " + request.supplierId()));
        // INV-16: locked first, so its credit is taken by one purchase at a time (T-14)
        supplierRepository.findByIdForUpdate(supplier.getId());
        if (supplier.getStatus() != SupplierStatus.ACTIVO) {
            throw new IllegalArgumentException("El proveedor '" + supplier.getName() + "' no está activo.");
        }

        // COM-22: the server decides what a purchase from a text is, not the screen
        PurchaseReading reading;
        try {
            reading = request.readingId() != null ? lockUnusedReading(request.readingId()) : null;
        } catch (IllegalArgumentException e) {
            // The same request at the same time waited on the reading and the first one used it: that purchase is it
            replayed = replayedPurchase(request);
            if (replayed.isPresent()) {
                return replayed.get();
            }
            throw e;
        }
        // INV-19: armed from Para pedir with the costs of the system, it waits for its real costs like one from a text
        boolean fromText = estimatedCosts || (reading != null && reading.getSource() == PurchaseReadingSource.TEXT);
        if (fromText && request.deliveryStatus() == DeliveryStatus.ENTREGADO) {
            throw new IllegalArgumentException(TEXT_STAYS_PENDING);
        }

        LocalDate today = StoreFormat.today(clock);
        LocalDate purchaseDate = request.purchaseDate() != null ? request.purchaseDate() : today;
        if (purchaseDate.isAfter(today)) {
            throw new IllegalArgumentException(FUTURE_DATE);
        }
        Delivery delivery = resolveDelivery(request.deliveryType(), request.deliveryStatus(), request.deliveryDate(),
            purchaseDate, today);

        List<PurchaseItem> items = new ArrayList<>();
        List<CostUpdate> costUpdates = new ArrayList<>();
        Set<UUID> updatedProducts = new HashSet<>();
        BigDecimal itemsTotal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        for (PurchaseItemRequest itemReq : request.items()) {
            PurchaseItem item = newLine(itemReq, costUpdates, updatedProducts);
            items.add(item);
            itemsTotal = itemsTotal.add(item.getSubtotal());
        }

        BigDecimal shippingCost = request.shippingCost() != null
            ? request.shippingCost().setScale(2, RoundingMode.HALF_UP)
            : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        if (shippingCost.signum() < 0) {
            throw new IllegalArgumentException("El costo de envío no puede ser negativo.");
        }

        placeInStore(costUpdates, items, shippingCost);

        // The shipping is paid by an account (P-24) or by a person (DEU-02), exactly one
        UUID shippingAccountId = shippingCost.signum() > 0 ? request.shippingAccountId() : null;
        UUID shippingCreditorId = shippingCost.signum() > 0 ? request.shippingCreditorId() : null;
        if (shippingCost.signum() > 0 && (shippingAccountId == null) == (shippingCreditorId == null)) {
            throw new IllegalArgumentException(SHIPPING_SOURCE_REQUIRED);
        }

        // Lock order for every money operation: cash session, then the people who pay the first payment or the
        // shipping, then the accounts of the shipping and the first payment, each group together by id (T-14)
        PurchasePaymentRequest initialPayment = request.initialPayment();
        UUID paymentAccountId = initialPayment != null ? initialPayment.accountId() : null;
        lockPayers(shippingAccountId, paymentAccountId);
        Set<UUID> payerCreditors = new HashSet<>();
        if (initialPayment != null && initialPayment.creditorId() != null && initialPayment.accountId() == null) {
            payerCreditors.add(initialPayment.creditorId());
        }
        if (shippingCreditorId != null) payerCreditors.add(shippingCreditorId);
        if (!payerCreditors.isEmpty()) {
            creditorRepository.findAllByIdForUpdate(payerCreditors);
        }
        Creditor shippingCreditor = shippingCreditorId != null ? activeCreditor(shippingCreditorId) : null;
        Set<UUID> payerAccounts = new HashSet<>();
        if (shippingAccountId != null) payerAccounts.add(shippingAccountId);
        if (paymentAccountId != null) payerAccounts.add(paymentAccountId);
        if (!payerAccounts.isEmpty()) {
            financialAccountRepository.findAllByIdForUpdate(payerAccounts);
        }

        // Category and accounts are resolved before saving anything (RG-05); lock order: session, then account (T-14)
        FinancialCategory shippingCategory = null;
        Payer shippingPayer = null;
        if (shippingAccountId != null) {
            shippingCategory = financialCategoryRepository
                .findBySystemKeyAndDeletedAtIsNull(FinancialCategorySystemKey.PURCHASE_SHIPPING)
                .orElseThrow(() -> new IllegalStateException(SHIPPING_CATEGORY_MISSING));
            shippingPayer = lockPayer(shippingAccountId);
        }

        Instant now = Instant.now(clock);
        Purchase purchase = Purchase.builder()
            .clientRequestId(request.clientRequestId())
            .purchaseNumber(formatPurchaseNumber(purchaseRepository.nextPurchaseNumber()))
            .supplier(supplier)
            .purchaseDate(purchaseDate)
            .status(PurchaseStatus.REGISTRADO)
            .itemsTotal(itemsTotal)
            .shippingCost(shippingCost)
            .totalAmount(itemsTotal.add(shippingCost))
            .paidAmount(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP))
            .consignment(Boolean.TRUE.equals(request.consignment()))
            .comment(request.comment() != null && !request.comment().isBlank() ? request.comment().trim() : null)
            .costToConfirm(fromText)
            .deliveryType(delivery.type())
            .deliveryStatus(delivery.status())
            .deliveryDate(delivery.date())
            // INV-18: when it was marked delivered
            .deliveredAt(delivery.status() == DeliveryStatus.ENTREGADO ? now : null)
            .createdBy(username)
            .createdAt(now)
            .build();
        items.forEach(item -> item.setPurchase(purchase));
        purchase.setItems(items);
        Purchase saved = purchaseRepository.save(purchase);
        try {
            // The insert runs here, so a request with the same id at the same time is caught by its index (COM-27)
            purchaseRepository.flush();
        } catch (DataIntegrityViolationException e) {
            throw ClientRequestRetry.translate(e, CLIENT_REQUEST_INDEX);
        }
        if (reading != null) {
            reading.setPurchaseId(saved.getId());
        }

        for (CostUpdate update : costUpdates) {
            applyCostUpdate(update, saved.getId(), username, now);
        }

        if (shippingPayer != null) {
            recordExpense(shippingPayer, shippingCategory, shippingCost, saved,
                "Envío pedido " + saved.getPurchaseNumber(), null, username);
        }
        if (shippingCreditor != null) {
            recordShippingCharge(saved, shippingCreditor, shippingCost, username);
        }

        // INV-16 (D8): the credit returns left with this supplier pays part of this purchase, before the first payment
        applySupplierCredit(saved, username);
        // Saved in the same transaction: a rejected payment leaves no purchase (RG-05)
        if (initialPayment != null) {
            applyPayment(saved, initialPayment, username);
            saved = purchaseRepository.save(saved);
        }
        // INV-14: registered as delivered, it enters the stock now, locked last (T-14)
        inventoryService.syncPurchase(saved, false, List.of(), null, username);

        return PurchaseResponse.detail(saved, shippingPayer != null ? shippingPayer.account() : null, shippingCreditor, null);
    }

    @Override
    public PurchaseResponse updatePurchase(UUID purchaseId, PurchaseUpdateRequest request, String username) {
        if (request.reason() == null || request.reason().isBlank()) {
            throw new IllegalArgumentException(EDIT_REASON_REQUIRED);
        }
        // COM-22: the arrival has its own reason, and it is the only edit that ends «costo por confirmar»
        boolean arrival = Boolean.TRUE.equals(request.arrival());
        String reason = arrival ? ARRIVAL_REASON : request.reason().trim();
        if (request.items() == null || request.items().isEmpty()) {
            throw new IllegalArgumentException(NO_ITEMS);
        }
        if (arrival && request.deliveryStatus() != DeliveryStatus.ENTREGADO) {
            throw new IllegalArgumentException(ARRIVAL_NOT_DELIVERED);
        }
        if (!arrival && request.readingId() != null) {
            throw new IllegalArgumentException(READING_ONLY_ON_ARRIVAL);
        }

        // Lock order: purchase, then the reading, then cash session, then accounts (T-14)
        Purchase purchase = lockPurchase(purchaseId);
        if (purchase.getStatus() == PurchaseStatus.ANULADO) {
            throw new IllegalStateException(VOIDED_PURCHASE);
        }
        if (purchase.isHistorical()) {
            throw new IllegalStateException(HISTORICAL_PURCHASE);
        }
        boolean wasDelivered = purchase.getDeliveryStatus() == DeliveryStatus.ENTREGADO;
        PurchaseReading reading = request.readingId() != null ? lockUnusedReading(request.readingId()) : null;
        if (reading != null && reading.getSource() != PurchaseReadingSource.PHOTO) {
            throw new IllegalArgumentException(ARRIVAL_READING_NOT_PHOTO);
        }
        List<String> changes = new ArrayList<>();
        if (arrival && Boolean.TRUE.equals(purchase.getCostToConfirm())) {
            changes.add("Costos confirmados");
        }

        // Header, validated as when registering (COM-02, COM-07)
        Supplier supplier = purchase.getSupplier();
        if (!supplier.getId().equals(request.supplierId())) {
            // INV-16: its returns and the credit it used belong to the supplier it has
            boolean usedCredit = purchase.getPayments().stream()
                .anyMatch(p -> p.getStatus() == PurchasePaymentRecordStatus.ACTIVO && Boolean.TRUE.equals(p.getSupplierCredit()));
            if (purchase.hasActiveReturns() || usedCredit) {
                throw new IllegalArgumentException(String.format(RETURNS_KEEP_SUPPLIER, supplier.getName()));
            }
            supplier = supplierRepository.findById(request.supplierId())
                .orElseThrow(() -> new ResourceNotFoundException("Proveedor no encontrado con ID: " + request.supplierId()));
            if (supplier.getStatus() != SupplierStatus.ACTIVO) {
                throw new IllegalArgumentException("El proveedor '" + supplier.getName() + "' no está activo.");
            }
            changes.add("Proveedor: " + purchase.getSupplier().getName() + " → " + supplier.getName());
        }
        LocalDate today = StoreFormat.today(clock);
        LocalDate purchaseDate = request.purchaseDate() != null ? request.purchaseDate() : purchase.getPurchaseDate();
        if (purchaseDate.isAfter(today)) {
            throw new IllegalArgumentException(FUTURE_DATE);
        }
        trackChange(changes, "Fecha", purchase.getPurchaseDate(), purchaseDate);
        Delivery delivery = resolveDelivery(request.deliveryType(), request.deliveryStatus(), request.deliveryDate(),
            purchaseDate, today);
        if (delivery.status() != DeliveryStatus.ENTREGADO && purchase.hasActiveReturns()) {
            throw new IllegalArgumentException(RETURNS_STAY_DELIVERED);
        }
        trackChange(changes, "Tipo de entrega", purchase.getDeliveryType(), delivery.type());
        trackChange(changes, "Estado de entrega", purchase.getDeliveryStatus(), delivery.status());
        trackChange(changes, "Fecha de entrega", purchase.getDeliveryDate(), delivery.date());
        boolean consignment = Boolean.TRUE.equals(request.consignment());
        if (consignment != Boolean.TRUE.equals(purchase.getConsignment())) {
            changes.add(consignment ? "Pasa a consignación" : "Deja de ser consignación");
        }
        String comment = request.comment() != null && !request.comment().isBlank() ? request.comment().trim() : null;
        if (!Objects.equals(comment, purchase.getComment())) {
            changes.add("Comentario cambiado");
        }

        // Lines: kept (and changed) by id, added without id, removed when missing (COM-11)
        Set<UUID> linesBefore = new HashSet<>();
        purchase.getItems().forEach(item -> linesBefore.add(item.getId()));
        Map<UUID, PurchaseItem> activeLines = new LinkedHashMap<>();
        purchase.getItems().stream().filter(item -> !item.isRemoved()).forEach(item -> activeLines.put(item.getId(), item));
        Set<UUID> keptLines = new HashSet<>();
        List<PurchaseItem> addedLines = new ArrayList<>();
        List<CostUpdate> costUpdates = new ArrayList<>();
        Set<UUID> updatedProducts = new HashSet<>();
        BigDecimal itemsTotal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        Instant now = Instant.now(clock);

        for (PurchaseItemRequest itemReq : request.items()) {
            if (itemReq.itemId() == null) {
                PurchaseItem item = newLine(itemReq, costUpdates, updatedProducts);
                item.setPurchase(purchase);
                addedLines.add(item);
                itemsTotal = itemsTotal.add(item.getSubtotal());
                changes.add((item.isBonus() ? "Bonificación agregada: " : "Línea agregada: ") + item.getProductName()
                    + (item.getPresentationName() != null ? " · " + item.getPresentationName() : "")
                    + " × " + quantityText(item.getQuantity())
                    + (item.isBonus() ? "" : " a " + StoreFormat.money(item.getUnitCost())));
                continue;
            }
            PurchaseItem item = activeLines.get(itemReq.itemId());
            if (item == null) {
                throw new ResourceNotFoundException("Línea no encontrada con ID: " + itemReq.itemId());
            }
            if (!keptLines.add(item.getId())) {
                throw new IllegalArgumentException(String.format(REPEATED_LINE, item.getProductName()));
            }
            if (!item.getProduct().getId().equals(itemReq.productId())) {
                throw new IllegalArgumentException(LINE_PRODUCT_CHANGED);
            }
            // COM-28: a line is paid or a bonus for its whole life (D2)
            if (item.isBonus() != Boolean.TRUE.equals(itemReq.bonus())) {
                throw new IllegalArgumentException(LINE_BONUS_CHANGED);
            }
            Product product = item.getProduct();
            LineValues values = lineValues(product, itemReq, item);
            CostUpdate costUpdate = planCostUpdateIfConfirmed(product, values.baseUnitCost(), itemReq, costUpdates, updatedProducts);
            if (costUpdate != null) {
                costUpdate.line = item;
                item.setCostUpdated(true);
            }
            if (!Objects.equals(values.presentationName(), item.getPresentationName())) {
                changes.add("Empaque de " + item.getProductName() + ": " + packageText(item.getPresentationName(), product)
                    + " → " + packageText(values.presentationName(), product));
            }
            if (values.quantity().compareTo(item.getQuantity()) != 0) {
                changes.add("Cantidad de " + item.getProductName() + (item.isBonus() ? " (bonificación)" : "") + ": "
                    + quantityText(item.getQuantity())
                    + " → " + quantityText(values.quantity()));
            }
            if (values.unitCost().compareTo(item.getUnitCost()) != 0) {
                changes.add("Costo de " + item.getProductName() + ": " + StoreFormat.money(item.getUnitCost())
                    + " → " + StoreFormat.money(values.unitCost()));
            }
            // INV-16: what went back to the supplier stays below what the line says arrived
            BigDecimal returned = PurchaseResponse.returnedOf(purchase, item);
            BigDecimal newBase = values.baseQuantity() != null ? values.baseQuantity() : values.quantity();
            if (returned.signum() > 0 && newBase.compareTo(returned) < 0) {
                throw new IllegalArgumentException(String.format(LINE_BELOW_RETURNED, item.getProductName(),
                    InventoryServiceImpl.quantityText(returned, product.getSaleUnit())));
            }
            values.applyTo(item);
            itemsTotal = itemsTotal.add(values.subtotal());
        }
        for (PurchaseItem item : activeLines.values()) {
            if (!keptLines.contains(item.getId()) && PurchaseResponse.returnedOf(purchase, item).signum() > 0) {
                throw new IllegalArgumentException(String.format(LINE_RETURNED_REMOVED, item.getProductName()));
            }
            if (!keptLines.contains(item.getId())) {
                item.setRemovedBy(username);
                item.setRemovedAt(now);
                changes.add((item.isBonus() ? "Bonificación quitada: " : "Línea quitada: ") + item.getProductName());
            }
        }
        // INV-07: the cost placed in the store uses the shipping of the edit and its active lines
        List<PurchaseItem> activeAfterEdit = new ArrayList<>(addedLines);
        activeLines.values().stream().filter(line -> keptLines.contains(line.getId())).forEach(activeAfterEdit::add);
        placeInStore(costUpdates, activeAfterEdit, request.shippingCost() != null
            ? request.shippingCost().setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
        for (CostUpdate update : costUpdates) {
            changes.add("Producto " + update.product().getName() + ": costo " + StoreFormat.money(update.product().getBuyPrice())
                + " → " + StoreFormat.money(update.newCost()) + ", precio " + StoreFormat.money(update.product().getSellPrice())
                + " → " + StoreFormat.money(update.newSellPrice()));
        }

        // What was paid, by accounts or people, is never left above the total (COM-12), nor above what is owed once
        // the returns to the supplier are taken off (INV-16)
        BigDecimal owedAfterEdit = itemsTotal.subtract(purchase.getReturnedAmount());
        if (purchase.getReturnedAmount().signum() > 0 && owedAfterEdit.compareTo(purchase.getPaidAmount()) < 0) {
            throw new IllegalArgumentException(String.format(OWED_BELOW_PAID, StoreFormat.money(owedAfterEdit),
                StoreFormat.money(purchase.getPaidAmount())));
        }
        if (itemsTotal.compareTo(purchase.getPaidAmount()) < 0) {
            throw new IllegalArgumentException(String.format(TOTAL_BELOW_PAID, StoreFormat.money(itemsTotal),
                StoreFormat.money(purchase.getPaidAmount())));
        }
        if (itemsTotal.compareTo(purchase.getItemsTotal()) != 0) {
            changes.add("Total: " + StoreFormat.money(purchase.getItemsTotal()) + " → " + StoreFormat.money(itemsTotal));
        }

        // Shipping: a change voids its Transporte expense, or what the person paid, and records a new one
        // (COM-12, P-24, DEU-02)
        BigDecimal shippingCost = request.shippingCost() != null
            ? request.shippingCost().setScale(2, RoundingMode.HALF_UP)
            : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        if (shippingCost.signum() < 0) {
            throw new IllegalArgumentException("El costo de envío no puede ser negativo.");
        }
        List<FinancialTransaction> shippingTxs = shippingExpenses(purchase).stream()
            .filter(tx -> tx.getStatus() == FinancialTransactionStatus.ACTIVO)
            .toList();
        List<PurchaseShippingCharge> shippingCharges = purchaseShippingChargeRepository.findByPurchaseId(purchaseId).stream()
            .filter(c -> c.getStatus() == PurchasePaymentRecordStatus.ACTIVO)
            .toList();
        UUID currentShippingAccountId = shippingTxs.isEmpty() ? null : shippingTxs.get(0).getSourceAccount().getId();
        UUID currentShippingCreditorId = shippingCharges.isEmpty() ? null : shippingCharges.get(0).getCreditor().getId();
        UUID newShippingAccountId = shippingCost.signum() > 0 ? request.shippingAccountId() : null;
        UUID newShippingCreditorId = shippingCost.signum() > 0 ? request.shippingCreditorId() : null;
        if (newShippingAccountId != null && newShippingCreditorId != null) {
            throw new IllegalArgumentException(SHIPPING_SOURCE_REQUIRED);
        }
        boolean shippingChanges = shippingCost.compareTo(purchase.getShippingCost()) != 0
            || (newShippingAccountId != null && !newShippingAccountId.equals(currentShippingAccountId))
            || (newShippingCreditorId != null && !newShippingCreditorId.equals(currentShippingCreditorId));
        if (shippingChanges && shippingCost.signum() > 0 && newShippingAccountId == null && newShippingCreditorId == null) {
            throw new IllegalArgumentException(SHIPPING_SOURCE_REQUIRED);
        }

        if (changes.isEmpty() && !shippingChanges) {
            throw new IllegalArgumentException(NO_CHANGES);
        }

        if (shippingChanges) {
            FinancialCategory shippingCategory = newShippingAccountId != null
                ? financialCategoryRepository.findBySystemKeyAndDeletedAtIsNull(FinancialCategorySystemKey.PURCHASE_SHIPPING)
                    .orElseThrow(() -> new IllegalStateException(SHIPPING_CATEGORY_MISSING))
                : null;
            // Lock order: the open session for a new Caja expense and the session of the old one (rejected when
            // closed), then the old and new people, then the old and new accounts, each group together by id (T-14)
            lockPayers(newShippingAccountId);
            shippingTxs.stream().map(FinancialTransaction::getCashSessionId).filter(Objects::nonNull).distinct()
                .forEach(sessionId -> cashSessionRepository.findByIdForUpdate(sessionId)
                    .filter(cs -> cs.getStatus() == CashSessionStatus.ABIERTA)
                    .orElseThrow(() -> new IllegalStateException(CLOSED_SESSION_SHIPPING)));
            Set<UUID> shippingCreditors = new HashSet<>();
            shippingCharges.forEach(c -> shippingCreditors.add(c.getCreditor().getId()));
            if (newShippingCreditorId != null) shippingCreditors.add(newShippingCreditorId);
            if (!shippingCreditors.isEmpty()) {
                creditorRepository.findAllByIdForUpdate(shippingCreditors);
            }
            Creditor newCreditor = newShippingCreditorId != null ? activeCreditor(newShippingCreditorId) : null;
            Set<UUID> shippingAccounts = new HashSet<>();
            shippingTxs.forEach(tx -> shippingAccounts.add(tx.getSourceAccount().getId()));
            if (newShippingAccountId != null) shippingAccounts.add(newShippingAccountId);
            if (!shippingAccounts.isEmpty()) {
                financialAccountRepository.findAllByIdForUpdate(shippingAccounts);
            }

            // DEU-02: what a person paid leaves their debt; it never goes below 0, counting what they pay now
            for (PurchaseShippingCharge charge : shippingCharges) {
                BigDecimal stays = newCreditor != null && newCreditor.getId().equals(charge.getCreditor().getId())
                    ? shippingCost : BigDecimal.ZERO;
                ensureDebtCovers(charge.getCreditor(), charge.getAmount().subtract(stays), SHIPPING_REPAID);
                // DEU-03 (062): a shipping already paid to the person is not changed while its repayment stands
                ensureNotRepaid(charge);
            }

            String oldShipping = shippingText(purchase.getShippingCost(), !shippingTxs.isEmpty()
                ? shippingTxs.get(0).getSourceAccount().getName()
                : !shippingCharges.isEmpty() ? shippingCharges.get(0).getCreditor().getName() : null);
            voidExpenses(shippingTxs, CLOSED_SESSION_SHIPPING, reason, username, now);
            shippingCharges.forEach(c -> markVoided(c, reason, username, now));
            String newShipping = shippingText(shippingCost, null);
            if (shippingCategory != null) {
                Payer payer = lockPayer(newShippingAccountId);
                recordExpense(payer, shippingCategory, shippingCost, purchase,
                    "Envío pedido " + purchase.getPurchaseNumber(), null, username);
                newShipping = shippingText(shippingCost, payer.account().getName());
            } else if (newCreditor != null) {
                // The voided one is written first, so the unique active shipping holds (V30)
                purchaseShippingChargeRepository.flush();
                recordShippingCharge(purchase, newCreditor, shippingCost, username);
                newShipping = shippingText(shippingCost, newCreditor.getName());
            }
            changes.add("Envío: " + oldShipping + " → " + newShipping);
        }

        purchase.setSupplier(supplier);
        purchase.setPurchaseDate(purchaseDate);
        purchase.setDeliveryType(delivery.type());
        markDelivered(purchase, wasDelivered, delivery.status(), now);
        purchase.setDeliveryStatus(delivery.status());
        purchase.setDeliveryDate(delivery.date());
        purchase.setConsignment(consignment);
        purchase.setComment(comment);
        purchase.getItems().addAll(addedLines);
        purchase.setItemsTotal(itemsTotal);
        purchase.setShippingCost(shippingCost);
        purchase.setTotalAmount(itemsTotal.add(shippingCost));
        purchase.getRevisions().add(0, PurchaseRevision.builder()
            .purchase(purchase)
            .reason(reason)
            .changes(String.join(" · ", changes))
            .revisedBy(username)
            .revisedAt(now)
            .build());
        if (arrival) {
            purchase.setCostToConfirm(false);
        }
        if (reading != null) {
            reading.setPurchaseId(purchaseId);
        }
        purchase.setUpdatedBy(username);
        purchase.setUpdatedAt(now);
        purchaseRepository.save(purchase);

        for (CostUpdate update : costUpdates) {
            applyCostUpdate(update, purchaseId, username, now);
        }
        // INV-14: delivered, an edit moves only the difference; back to pending, out what it put
        purchaseRepository.flush();
        // Saving merges the purchase, which puts managed copies of the new lines in its list: the lines added are the
        // ones without an id before the edit
        List<PurchaseItem> addedManaged = purchase.getItems().stream()
            .filter(item -> !linesBefore.contains(item.getId()))
            .toList();
        inventoryService.syncPurchase(purchase, wasDelivered, addedManaged, reason, username);
        return getPurchaseById(purchaseId);
    }

    /** INV-16 (D8): a payment «Saldo a favor» for what the supplier's credit covers, without money. */
    private void applySupplierCredit(Purchase purchase, String username) {
        UUID supplierId = purchase.getSupplier().getId();
        BigDecimal credit = supplierReturnRepository.sumActiveCredit(supplierId)
            .subtract(supplierReturnRepository.sumCreditUsed(supplierId));
        BigDecimal amount = credit.min(purchase.getBalance());
        if (amount.signum() <= 0) {
            return;
        }
        Instant now = Instant.now(clock);
        purchase.getPayments().add(PurchasePayment.builder()
            .purchase(purchase)
            .amount(amount.setScale(2, RoundingMode.HALF_UP))
            .supplierCredit(true)
            .status(PurchasePaymentRecordStatus.ACTIVO)
            .paymentDate(now)
            // CAJ-11: no movement, so it counts for the day it is recorded
            .operationDate(StoreFormat.storeDay(now))
            .createdBy(username)
            .createdAt(now)
            .build());
        purchase.setPaidAmount(purchase.getPaidAmount().add(amount.setScale(2, RoundingMode.HALF_UP)));
        purchaseRepository.save(purchase);
    }

    @Override
    public PurchaseResponse registerPayment(UUID purchaseId, PurchasePaymentRequest request, String username) {
        // Lock order: purchase, then the person or the cash session and the account (T-14)
        Purchase purchase = lockPurchase(purchaseId);
        if (purchase.getStatus() == PurchaseStatus.ANULADO) {
            throw new IllegalStateException(VOIDED_PURCHASE);
        }
        applyPayment(purchase, request, username);
        Purchase saved = purchaseRepository.save(purchase);

        return getPurchaseById(saved.getId());
    }

    /**
     * COM-05 / DEU-02: a payment from an account generates a Pedido expense; one made by an active person only
     * raises the debt with them, since no money left the business until it is repaid (DEU-03).
     */
    private void applyPayment(Purchase purchase, PurchasePaymentRequest request, String username) {
        if (request == null || (request.accountId() == null) == (request.creditorId() == null)) {
            throw new IllegalArgumentException(PAYMENT_SOURCE_REQUIRED);
        }
        BigDecimal amount = FinancialTransactionServiceImpl.normalizeAmount(request.amount());
        BigDecimal balance = purchase.getBalance();
        if (amount.compareTo(balance) > 0) {
            throw new IllegalArgumentException("El pago supera el saldo pendiente del pedido (" + StoreFormat.money(balance) + ").");
        }

        Instant now = Instant.now(clock);
        PurchasePayment.PurchasePaymentBuilder payment = PurchasePayment.builder()
            .purchase(purchase)
            .amount(amount)
            .status(PurchasePaymentRecordStatus.ACTIVO)
            .createdBy(username)
            .createdAt(now);

        if (request.creditorId() != null) {
            Creditor creditor = activeCreditor(request.creditorId());
            // CAJ-11: no movement, so it counts for the day it is recorded
            payment.creditor(creditor).paymentDate(now).operationDate(StoreFormat.storeDay(now));
        } else {
            FinancialCategory paymentCategory = financialCategoryRepository
                .findBySystemKeyAndDeletedAtIsNull(FinancialCategorySystemKey.PURCHASE_PAYMENT)
                .orElseThrow(() -> new IllegalStateException(PAYMENT_CATEGORY_MISSING));
            Payer payer = lockPayer(request.accountId());

            String notes = request.notes() != null && !request.notes().isBlank() ? request.notes().trim() : null;
            FinancialTransaction tx = recordExpense(payer, paymentCategory, amount, purchase,
                "Pago pedido " + purchase.getPurchaseNumber(), notes, username);
            payment.account(payer.account()).paymentDate(tx.getTransactionDate()).operationDate(tx.getOperationDate())
                .financialTransactionId(tx.getId());
        }

        purchase.getPayments().add(payment.build());
        purchase.setPaidAmount(purchase.getPaidAmount().add(amount));
        purchase.setUpdatedBy(username);
        purchase.setUpdatedAt(now);
    }

    @Override
    public PurchaseResponse updateDelivery(UUID purchaseId, PurchaseDeliveryRequest request, String username) {
        Purchase purchase = lockPurchase(purchaseId);
        if (purchase.getStatus() == PurchaseStatus.ANULADO) {
            throw new IllegalStateException(VOIDED_PURCHASE);
        }
        if (purchase.isHistorical()) {
            throw new IllegalStateException(HISTORICAL_PURCHASE);
        }
        Delivery delivery = resolveDelivery(request.deliveryType(), request.deliveryStatus(), request.deliveryDate(),
            purchase.getPurchaseDate(), StoreFormat.today(clock));
        if (delivery.status() != DeliveryStatus.ENTREGADO && purchase.hasActiveReturns()) {
            throw new IllegalArgumentException(RETURNS_STAY_DELIVERED);
        }
        boolean wasDelivered = purchase.getDeliveryStatus() == DeliveryStatus.ENTREGADO;
        purchase.setDeliveryType(delivery.type());
        markDelivered(purchase, wasDelivered, delivery.status(), Instant.now(clock));
        purchase.setDeliveryStatus(delivery.status());
        purchase.setDeliveryDate(delivery.date());
        purchase.setUpdatedBy(username);
        purchase.setUpdatedAt(Instant.now(clock));
        purchaseRepository.save(purchase);
        // INV-14: Entregado adds; back to Pendiente takes out what it put, even if the stock goes below 0
        inventoryService.syncPurchase(purchase, wasDelivered, List.of(), null, username);
        return getPurchaseById(purchaseId);
    }

    @Override
    public PurchaseResponse voidPayment(UUID purchaseId, UUID paymentId, VoidPurchaseRequest request, String username) {
        String voidReason = requireVoidReason(request);

        // Lock order: purchase, then cash session, then accounts (T-14)
        Purchase purchase = lockPurchase(purchaseId);
        if (purchase.getStatus() == PurchaseStatus.ANULADO) {
            throw new IllegalStateException(VOIDED_PURCHASE);
        }
        PurchasePayment payment = purchase.getPayments().stream()
            .filter(p -> p.getId().equals(paymentId))
            .findFirst()
            .orElseThrow(() -> new ResourceNotFoundException("Pago no encontrado con ID: " + paymentId));
        if (payment.getStatus() == PurchasePaymentRecordStatus.ANULADO) {
            throw new IllegalStateException(ALREADY_VOIDED_PAYMENT);
        }
        if (payment.isHistorical()) {
            throw new IllegalStateException("El pago es histórico (migrado de la planilla): no se puede anular.");
        }

        Instant now = Instant.now(clock);
        if (Boolean.TRUE.equals(payment.getSupplierCredit())) {
            // INV-16: no movement to revert: the credit goes back to the supplier for its next purchase
        } else if (payment.getCreditor() != null) {
            // DEU-02: no movement to revert; the debt drops, but never below what was already repaid
            ensureDebtCovers(lockCreditor(payment.getCreditor().getId()), payment.getAmount(), PAYMENT_REPAID);
            ensureNotRepaid(payment);
        } else {
            FinancialTransaction tx = financialTransactionRepository.findById(payment.getFinancialTransactionId())
                .orElseThrow(() -> new IllegalStateException("No se encontró el movimiento del pago."));
            voidExpenses(List.of(tx), CLOSED_SESSION_PAYMENT, voidReason, username, now);
        }
        markVoided(payment, voidReason, username, now);
        purchase.setPaidAmount(purchase.getPaidAmount().subtract(payment.getAmount()));
        purchase.setUpdatedBy(username);
        purchase.setUpdatedAt(now);
        purchaseRepository.save(purchase);

        return getPurchaseById(purchaseId);
    }

    @Override
    public PurchaseResponse voidPurchase(UUID purchaseId, VoidPurchaseRequest request, String username) {
        String voidReason = requireVoidReason(request);

        // Lock order: purchase, then cash session, then accounts (T-14)
        Purchase purchase = lockPurchase(purchaseId);
        if (purchase.getStatus() == PurchaseStatus.ANULADO) {
            throw new IllegalStateException(ALREADY_VOIDED_PURCHASE);
        }
        if (purchase.isHistorical()) {
            throw new IllegalStateException(HISTORICAL_PURCHASE);
        }
        // INV-16: its returns settled money and stock against it; they are voided first
        if (purchase.hasActiveReturns()) {
            throw new IllegalStateException(HAS_RETURNS);
        }

        // Lock order: purchase, then the open session of its Caja movements, then people, then accounts (T-14)
        List<FinancialTransaction> movements = financialTransactionRepository.findByPurchaseIdOrderByTransactionDateAsc(purchaseId);
        movements.stream()
            .filter(tx -> tx.getStatus() == FinancialTransactionStatus.ACTIVO && tx.getCashSessionId() != null)
            .map(FinancialTransaction::getCashSessionId)
            .distinct()
            .forEach(sessionId -> cashSessionRepository.findByIdForUpdate(sessionId)
                .filter(cs -> cs.getStatus() == CashSessionStatus.ABIERTA)
                .orElseThrow(() -> new IllegalStateException(CLOSED_SESSION_PURCHASE)));

        // Payments and shipping paid by people: nothing is voided if any debt would go below 0 (DEU-02)
        Map<UUID, BigDecimal> paidByCreditor = new HashMap<>();
        purchase.getPayments().stream()
            .filter(p -> p.getStatus() == PurchasePaymentRecordStatus.ACTIVO && p.getCreditor() != null)
            .forEach(p -> paidByCreditor.merge(p.getCreditor().getId(), p.getAmount(), BigDecimal::add));
        Set<UUID> payingCreditors = new HashSet<>(paidByCreditor.keySet());
        List<PurchaseShippingCharge> shippingCharges = purchaseShippingChargeRepository.findByPurchaseId(purchaseId).stream()
            .filter(c -> c.getStatus() == PurchasePaymentRecordStatus.ACTIVO)
            .toList();
        shippingCharges.forEach(c -> paidByCreditor.merge(c.getCreditor().getId(), c.getAmount(), BigDecimal::add));
        if (!paidByCreditor.isEmpty()) {
            for (Creditor creditor : creditorRepository.findAllByIdForUpdate(paidByCreditor.keySet())) {
                ensureDebtCovers(creditor, paidByCreditor.get(creditor.getId()),
                    payingCreditors.contains(creditor.getId()) ? PAYMENT_REPAID : SHIPPING_REPAID);
            }
            // DEU-03 (062): nothing is voided while a payment or shipping of it is paid to the person
            purchase.getPayments().stream()
                .filter(p -> p.getStatus() == PurchasePaymentRecordStatus.ACTIVO && p.getCreditor() != null)
                .forEach(this::ensureNotRepaid);
            shippingCharges.forEach(this::ensureNotRepaid);
        }

        // Payments and shipping: every movement linked to the purchase (P-24, COM-06)
        Instant now = Instant.now(clock);
        voidExpenses(movements, CLOSED_SESSION_PURCHASE, voidReason, username, now);
        purchase.getPayments().stream()
            .filter(p -> p.getStatus() == PurchasePaymentRecordStatus.ACTIVO)
            .forEach(p -> markVoided(p, voidReason, username, now));
        shippingCharges.forEach(c -> markVoided(c, voidReason, username, now));

        // Product cost and price changes (COM-03) stay: they are corrected from the catalog
        purchase.setPaidAmount(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
        purchase.setStatus(PurchaseStatus.ANULADO);
        purchase.setVoidedBy(username);
        purchase.setVoidedAt(now);
        purchase.setVoidReason(voidReason);
        purchase.setUpdatedBy(username);
        purchase.setUpdatedAt(now);
        purchaseRepository.save(purchase);
        // INV-14: a voided purchase takes out of the stock what it put
        inventoryService.syncPurchase(purchase, true, List.of(), voidReason, username);

        return getPurchaseById(purchaseId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PaymentAccountResponse> getPaymentAccounts() {
        return financialAccountRepository.findByDeletedAtIsNullOrderByNameAsc().stream()
            .map(a -> new PaymentAccountResponse(a.getId(), a.getName(), a.getColor(), Boolean.TRUE.equals(a.getIsCashAccount()),
                Boolean.TRUE.equals(a.getIsQrAccount())))
            .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public PriceSuggestionResponse suggestPrice(UUID productId, BigDecimal newCost) {
        Product product = productRepository.findById(productId)
            .orElseThrow(() -> new ResourceNotFoundException("Producto no encontrado con ID: " + productId));
        if (newCost == null || newCost.signum() < 0) {
            throw new IllegalArgumentException("El costo no puede ser negativo.");
        }
        BigDecimal cost = newCost.setScale(2, RoundingMode.HALF_UP);
        return new PriceSuggestionResponse(
            product.getId(),
            product.getBuyPrice(),
            product.getSellPrice(),
            product.getPercentageProfit(),
            cost,
            suggestedSellPrice(product.getBuyPrice(), product.getSellPrice(), cost)
        );
    }

    /**
     * Sell price that keeps the current percentage profit (COM-03): new cost × current price ÷ current cost,
     * rounded up to a whole boliviano. Null when the current cost is 0 (no percentage to keep).
     */
    static BigDecimal suggestedSellPrice(BigDecimal currentCost, BigDecimal currentSellPrice, BigDecimal newCost) {
        if (currentCost == null || currentCost.signum() <= 0) {
            return null;
        }
        return newCost.multiply(currentSellPrice)
            .divide(currentCost, 10, RoundingMode.HALF_UP)
            .setScale(0, RoundingMode.CEILING)
            .setScale(2, RoundingMode.HALF_UP);
    }

    // FIN-11: a historical purchase only accepts new payments while it has a balance (COM-08)
    static final String HISTORICAL_PURCHASE = "El pedido es histórico (migrado de la planilla): solo se le pueden registrar pagos.";

    static String formatPurchaseNumber(long sequenceValue) {
        return String.format("PED-%06d", sequenceValue);
    }

    // A new line (COM-02): the product cannot be deleted or special; it keeps the product cost of this moment
    // COM-27: the same new purchase sent again; the total and the number of lines tell it apart from another one
    private Optional<PurchaseResponse> replayedPurchase(PurchaseRequest request) {
        if (request.clientRequestId() == null) {
            return Optional.empty();
        }
        Optional<Purchase> existing = purchaseRepository.findByClientRequestId(request.clientRequestId());
        if (existing.isEmpty()) {
            return Optional.empty();
        }
        Purchase purchase = existing.get();
        BigDecimal total = request.shippingCost() != null
            ? request.shippingCost().setScale(2, RoundingMode.HALF_UP)
            : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        for (PurchaseItemRequest itemReq : request.items()) {
            Product product = productRepository.findById(itemReq.productId())
                .orElseThrow(() -> new ResourceNotFoundException("Producto no encontrado con ID: " + itemReq.productId()));
            total = total.add(lineValues(product, itemReq, null).subtotal());
        }
        if (purchase.getTotalAmount().compareTo(total) != 0 || purchase.getItems().size() != request.items().size()) {
            throw new DuplicateResourceException(String.format(CLIENT_REQUEST_MISMATCH, purchase.getPurchaseNumber()));
        }
        return Optional.of(getPurchaseById(purchase.getId()));
    }

    private PurchaseItem newLine(PurchaseItemRequest itemReq, List<CostUpdate> costUpdates, Set<UUID> updatedProducts) {
        Product product = productRepository.findById(itemReq.productId())
            .orElseThrow(() -> new ResourceNotFoundException("Producto no encontrado con ID: " + itemReq.productId()));
        if (product.getStatus() == ProductStatus.ELIMINADO) {
            throw new IllegalArgumentException("El producto '" + product.getName() + "' está eliminado.");
        }
        ProductServiceImpl.ensureNotSpecial(product);

        LineValues values = lineValues(product, itemReq, null);
        // COM-03: the line is compared with the supplier's last price (INV-07: the cost with shipping is apart)
        BigDecimal currentCost = product.registeredPurchaseCost().setScale(2, RoundingMode.HALF_UP);
        CostUpdate costUpdate = planCostUpdateIfConfirmed(product, values.baseUnitCost(), itemReq, costUpdates, updatedProducts);
        PurchaseItem item = PurchaseItem.builder()
            .product(product)
            .productName(product.getName())
            .productCode(product.getCode())
            .previousUnitCost(currentCost)
            .costUpdated(costUpdate != null)
            .bonus(Boolean.TRUE.equals(itemReq.bonus()))
            .build();
        values.applyTo(item);
        if (costUpdate != null) {
            costUpdate.line = item;
        }
        return item;
    }

    // «Unidad», «Kilo» or the package name, for the changes of an edit (COM-11, COM-29)
    private static String packageText(String presentationName, Product product) {
        if (presentationName != null) {
            return presentationName;
        }
        return product.getSaleUnit() == SaleUnit.KILOGRAM ? "Kilo" : "Unidad";
    }

    /**
     * The values of a line. A kept line (COM-11) that asks for the package it already has keeps its copy, even if the
     * package was deactivated or changed since; any other package must be active (COM-29).
     */
    private LineValues lineValues(Product product, PurchaseItemRequest itemReq, PurchaseItem keptLine) {
        ProductPresentation presentation = null;
        String presentationName = null;
        BigDecimal presentationBaseQuantity = null;
        if (itemReq.presentationId() != null) {
            if (keptLine != null && keptLine.getPresentation() != null
                    && keptLine.getPresentation().getId().equals(itemReq.presentationId())) {
                presentation = keptLine.getPresentation();
                presentationName = keptLine.getPresentationName();
                presentationBaseQuantity = keptLine.getPresentationBaseQuantity();
            } else {
                presentation = presentationService.findActivePresentation(product, itemReq.presentationId());
                presentationName = presentation.getName();
                presentationBaseQuantity = presentation.getBaseQuantity();
            }
        }
        BigDecimal quantity = presentation != null
            ? SaleServiceImpl.normalizePackQuantity(itemReq.quantity(), product.getName(), presentationName)
            : SaleServiceImpl.normalizeQuantity(itemReq.quantity(), product.getName(), product.getSaleUnit());
        if (Boolean.TRUE.equals(itemReq.bonus())) {
            // COM-28: a bonus comes free; its cost is never written by hand
            if (itemReq.unitCost() != null && itemReq.unitCost().signum() != 0) {
                throw new IllegalArgumentException(String.format(BONUS_COST, product.getName()));
            }
            BigDecimal zero = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            return new LineValues(quantity, zero, zero, presentation, presentationName, presentationBaseQuantity, zero);
        }
        if (itemReq.unitCost() == null || itemReq.unitCost().signum() < 0) {
            throw new IllegalArgumentException("El costo unitario de '" + product.getName() + "' no puede ser negativo.");
        }
        // Like the catalog prices, a cost has at most 2 decimals; it is not rounded silently
        if (itemReq.unitCost().stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException(String.format(COST_SCALE, product.getName()));
        }
        BigDecimal unitCost = itemReq.unitCost().setScale(2, RoundingMode.HALF_UP);
        BigDecimal baseUnitCost = presentationBaseQuantity != null
            ? unitCost.divide(presentationBaseQuantity, 2, RoundingMode.HALF_UP)
            : unitCost;
        return new LineValues(quantity, unitCost, unitCost.multiply(quantity).setScale(2, RoundingMode.HALF_UP),
            presentation, presentationName, presentationBaseQuantity, baseUnitCost);
    }

    // COM-03: only when the user confirmed it and the line cost differs from the supplier's last price (INV-07)
    private CostUpdate planCostUpdateIfConfirmed(Product product, BigDecimal unitCost, PurchaseItemRequest itemReq,
                                                 List<CostUpdate> costUpdates, Set<UUID> updatedProducts) {
        // INV-22: a bonus never changes the last cost nor raises the alert; the suggested price uses what was paid
        if (Boolean.TRUE.equals(itemReq.bonus())) {
            return null;
        }
        BigDecimal currentCost = product.registeredPurchaseCost().setScale(2, RoundingMode.HALF_UP);
        boolean costChanges = Boolean.TRUE.equals(itemReq.updateProductCost()) && unitCost.compareTo(currentCost) != 0;
        if (!costChanges) {
            return null;
        }
        CostUpdate update = planCostUpdate(product, unitCost, itemReq.newSellPrice(), updatedProducts);
        costUpdates.add(update);
        return update;
    }

    private static void trackChange(List<String> changes, String label, Object before, Object after) {
        if (!Objects.equals(before, after)) {
            changes.add(label + ": " + changeText(before) + " → " + changeText(after));
        }
    }

    // The words of the screens: 30/10/2026, «En tienda», «Entregado»
    private static String changeText(Object value) {
        return switch (value) {
            case null -> "—";
            case LocalDate date -> date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
            case DeliveryType type -> switch (type) {
                case EN_PUERTA -> "En puerta";
                case TERMINAL -> "En terminal";
                case EN_TIENDA -> "En tienda";
            };
            case DeliveryStatus status -> status == DeliveryStatus.ENTREGADO ? "Entregado" : "Pendiente";
            default -> value.toString();
        };
    }

    private static String quantityText(BigDecimal quantity) {
        return quantity.stripTrailingZeros().scale() <= 0
            ? quantity.setScale(0, RoundingMode.HALF_UP).toPlainString()
            : StoreFormat.number(quantity, 3);
    }

    private static String shippingText(BigDecimal amount, String accountName) {
        return StoreFormat.money(amount) + (accountName != null ? " (" + accountName + ")" : "");
    }

    private CostUpdate planCostUpdate(Product product, BigDecimal newCost, BigDecimal requestedSellPrice, Set<UUID> updatedProducts) {
        if (!updatedProducts.add(product.getId())) {
            throw new IllegalArgumentException("El producto '" + product.getName() + "' tiene más de una línea que actualiza su costo.");
        }
        // The catalog requires a cost greater than 0 (ProductRequest)
        if (newCost.signum() <= 0) {
            throw new IllegalArgumentException("El costo de '" + product.getName() + "' debe ser mayor a 0 para actualizar el producto.");
        }
        BigDecimal newSellPrice = requestedSellPrice != null
            ? requestedSellPrice.setScale(2, RoundingMode.HALF_UP)
            : product.getSellPrice().setScale(2, RoundingMode.HALF_UP);
        if (newSellPrice.signum() <= 0) {
            throw new IllegalArgumentException("El precio de venta de '" + product.getName() + "' debe ser mayor a 0.");
        }
        return new CostUpdate(product, newCost, newSellPrice);
    }

    private void applyCostUpdate(CostUpdate update, UUID purchaseId, String username, Instant now) {
        Product product = update.product();
        productPriceChangeRepository.save(ProductPriceChange.builder()
            .productId(product.getId())
            .previousBuyPrice(product.getBuyPrice())
            .newBuyPrice(update.newCost())
            .previousSellPrice(product.getSellPrice())
            .newSellPrice(update.newSellPrice())
            .source(PriceChangeSource.PURCHASE)
            .purchaseId(purchaseId)
            .changedBy(username)
            .changedAt(now)
            .build());

        BigDecimal fixedProfit = ProductServiceImpl.calculateFixedProfit(update.newCost(), update.newSellPrice());
        product.setLastPurchaseCost(update.supplierCost);
        product.setBuyPrice(update.newCost());
        product.setSellPrice(update.newSellPrice());
        product.setFixedProfit(fixedProfit);
        product.setPercentageProfit(ProductServiceImpl.calculatePercentageProfit(update.newCost(), fixedProfit));
        product.setUpdatedBy(username);
        product.setUpdatedAt(now);
        productRepository.save(product);
    }

    private Creditor lockCreditor(UUID creditorId) {
        return creditorRepository.findByIdForUpdate(creditorId)
            .orElseThrow(() -> new ResourceNotFoundException("Persona no encontrada con ID: " + creditorId));
    }

    // DEU-02: a person who pays a payment or the shipping must be active
    private Creditor activeCreditor(UUID creditorId) {
        Creditor creditor = lockCreditor(creditorId);
        if (creditor.getStatus() != CreditorStatus.ACTIVO) {
            throw new IllegalArgumentException("La persona '" + creditor.getName() + "' no está activa.");
        }
        return creditor;
    }

    // DEU-03 (062): what was already paid back to the person is voided only after voiding that repayment
    private void ensureNotRepaid(PurchasePayment payment) {
        if (creditorRepaymentItemRepository.existsActiveForPurchasePayments(List.of(payment.getId()))) {
            throw new IllegalStateException(String.format(PAYMENT_REPAID, payment.getCreditor().getName()));
        }
    }

    private void ensureNotRepaid(PurchaseShippingCharge charge) {
        if (creditorRepaymentItemRepository.existsActiveForShippingCharges(List.of(charge.getId()))) {
            throw new IllegalStateException(String.format(SHIPPING_REPAID, charge.getCreditor().getName()));
        }
    }

    // Voiding what a person paid lowers their debt; it cannot go below 0 (DEU-02)
    private void ensureDebtCovers(Creditor creditor, BigDecimal amount, String message) {
        if (amount.signum() > 0 && creditorRepository.computeDebt(creditor.getId()).compareTo(amount) < 0) {
            throw new IllegalStateException(String.format(message, creditor.getName()));
        }
    }

    // The shipping expenses of a purchase: its movements that no payment points to (P-24), oldest first
    private List<FinancialTransaction> shippingExpenses(Purchase purchase) {
        Set<UUID> paymentTxIds = new HashSet<>();
        purchase.getPayments().forEach(p -> paymentTxIds.add(p.getFinancialTransactionId()));
        return financialTransactionRepository.findByPurchaseIdOrderByTransactionDateAsc(purchase.getId()).stream()
            .filter(tx -> !paymentTxIds.contains(tx.getId()))
            .toList();
    }

    // DEU-02: the shipping paid by a person moves no money; it raises the debt with them until it is repaid
    private void recordShippingCharge(Purchase purchase, Creditor creditor, BigDecimal amount, String username) {
        Instant now = Instant.now(clock);
        purchaseShippingChargeRepository.save(PurchaseShippingCharge.builder()
            .purchase(purchase)
            .creditor(creditor)
            .amount(amount)
            .chargeDate(now)
            // CAJ-11: no movement, so it counts for the day it is recorded
            .operationDate(StoreFormat.storeDay(now))
            .status(PurchasePaymentRecordStatus.ACTIVO)
            .createdBy(username)
            .createdAt(now)
            .build());
    }

    // COM-24: a reading goes with one purchase; a failed one has nothing to compare
    private PurchaseReading lockUnusedReading(UUID readingId) {
        PurchaseReading reading = purchaseReadingRepository.findByIdForUpdate(readingId)
            .orElseThrow(() -> new IllegalArgumentException(READING_NOT_USABLE));
        if (reading.getStatus() != PurchaseReadingStatus.READ || reading.getPurchaseId() != null) {
            throw new IllegalArgumentException(READING_NOT_USABLE);
        }
        return reading;
    }

    private Purchase lockPurchase(UUID purchaseId) {
        return purchaseRepository.findByIdForUpdate(purchaseId)
            .orElseThrow(() -> new ResourceNotFoundException("Pedido no encontrado con ID: " + purchaseId));
    }

    // Every void needs a reason (RG-03), also when the service is called without bean validation
    private static String requireVoidReason(VoidPurchaseRequest request) {
        if (request == null || request.voidReason() == null || request.voidReason().isBlank()) {
            throw new IllegalArgumentException(VOID_REASON_REQUIRED);
        }
        return request.voidReason().trim();
    }

    /**
     * COM-07: no type means in store and no status means pending. While pending the date is the expected one (it
     * may be future); once delivered it defaults to today and must fall between the purchase date and today.
     */
    private static Delivery resolveDelivery(DeliveryType type, DeliveryStatus status, LocalDate date,
                                    LocalDate purchaseDate, LocalDate today) {
        DeliveryType deliveryType = type != null ? type : DeliveryType.EN_TIENDA;
        DeliveryStatus deliveryStatus = status != null ? status : DeliveryStatus.PENDIENTE;
        LocalDate deliveryDate = date;
        if (deliveryStatus == DeliveryStatus.ENTREGADO) {
            if (deliveryDate == null) {
                deliveryDate = today;
            }
            if (deliveryDate.isAfter(today)) {
                throw new IllegalArgumentException(FUTURE_DELIVERY_DATE);
            }
        }
        if (deliveryDate != null && deliveryDate.isBefore(purchaseDate)) {
            throw new IllegalArgumentException(DELIVERY_BEFORE_PURCHASE);
        }
        return new Delivery(deliveryType, deliveryStatus, deliveryDate);
    }

    // COM-09: voids the active expenses and gives each account its amount back. A Caja movement needs its own
    // session still open (CAJ-06, T-16); since only one session is open, at most one is locked. The purchase is
    // already locked, then the session, then the accounts in one query (T-14).
    private void voidExpenses(List<FinancialTransaction> txs, String closedSessionMessage, String voidReason,
                              String username, Instant now) {
        List<FinancialTransaction> active = txs.stream()
            .filter(tx -> tx.getStatus() == FinancialTransactionStatus.ACTIVO)
            .toList();
        if (active.isEmpty()) {
            return;
        }

        CashSession session = null;
        Set<UUID> sessionIds = new HashSet<>();
        active.stream().map(FinancialTransaction::getCashSessionId).filter(Objects::nonNull).forEach(sessionIds::add);
        for (UUID sessionId : sessionIds) {
            session = cashSessionRepository.findByIdForUpdate(sessionId)
                .filter(s -> s.getStatus() == CashSessionStatus.ABIERTA)
                .orElseThrow(() -> new IllegalStateException(closedSessionMessage));
        }

        Set<UUID> accountIds = new HashSet<>();
        active.forEach(tx -> accountIds.add(tx.getSourceAccount().getId()));
        Map<UUID, FinancialAccount> accounts = new HashMap<>();
        financialAccountRepository.findAllByIdForUpdate(accountIds).forEach(a -> accounts.put(a.getId(), a));

        for (FinancialTransaction tx : active) {
            FinancialAccount account = accounts.getOrDefault(tx.getSourceAccount().getId(), tx.getSourceAccount());
            account.setCurrentBalance(account.getCurrentBalance().add(tx.getAmount()));
            financialAccountRepository.save(account);

            tx.setStatus(FinancialTransactionStatus.ANULADO);
            tx.setVoidedBy(username);
            tx.setVoidedAt(now);
            tx.setVoidReason(voidReason);
            financialTransactionRepository.save(tx);
        }

        if (session != null) {
            // Flushes first so the repository sums see the voided movements
            financialTransactionRepository.flush();
            expectedCashCalculator.refresh(session);
            cashSessionRepository.save(session);
        }
    }

    private static void markVoided(PurchasePayment payment, String voidReason, String username, Instant now) {
        payment.setStatus(PurchasePaymentRecordStatus.ANULADO);
        payment.setVoidedBy(username);
        payment.setVoidedAt(now);
        payment.setVoidReason(voidReason);
    }

    private void markVoided(PurchaseShippingCharge charge, String voidReason, String username, Instant now) {
        charge.setStatus(PurchasePaymentRecordStatus.ANULADO);
        charge.setVoidedBy(username);
        charge.setVoidedAt(now);
        charge.setVoidReason(voidReason);
        purchaseShippingChargeRepository.save(charge);
    }

    // The open session is locked first when any of the accounts is Caja (T-14)
    private void lockPayers(UUID... accountIds) {
        for (UUID accountId : accountIds) {
            if (accountId != null && financialAccountRepository.existsByIdAndIsCashAccountTrue(accountId)) {
                cashSessionRepository.findByStatusForUpdate(CashSessionStatus.ABIERTA)
                    .orElseThrow(() -> new IllegalStateException(CASH_SESSION_REQUIRED));
                return;
            }
        }
    }

    private Payer lockPayer(UUID accountId) {
        CashSession session = null;
        if (financialAccountRepository.existsByIdAndIsCashAccountTrue(accountId)) {
            session = cashSessionRepository.findByStatusForUpdate(CashSessionStatus.ABIERTA)
                .orElseThrow(() -> new IllegalStateException(CASH_SESSION_REQUIRED));
        }
        FinancialAccount account = financialAccountRepository.findActiveByIdForUpdate(accountId)
            .orElseThrow(() -> new ResourceNotFoundException("Cuenta no encontrada con ID: " + accountId));
        return new Payer(account, session);
    }

    // Expense of a purchase (COM-06, P-24): GASTO_MANUAL so balances, summaries and the expected cash treat it
    // like any other expense; purchase_id keeps it out of Finanzas and POS edits and voids
    private FinancialTransaction recordExpense(Payer payer, FinancialCategory category, BigDecimal amount,
                                               Purchase purchase, String description, String notes, String username) {
        FinancialAccount account = payer.account();
        account.setCurrentBalance(account.getCurrentBalance().subtract(amount));
        financialAccountRepository.save(account);

        Instant now = Instant.now(clock);
        FinancialTransaction tx = financialTransactionRepository.save(FinancialTransaction.builder()
            .type(FinancialTransactionType.GASTO_MANUAL)
            .sourceAccount(account)
            .category(category)
            .amount(amount)
            .transactionDate(now)
            // CAJ-11: paid from Caja, it counts for the day of the session
            .operationDate(payer.session() != null ? payer.session().getOperationDate() : StoreFormat.storeDay(now))
            .description(description)
            .notes(notes)
            .status(FinancialTransactionStatus.ACTIVO)
            .purchaseId(purchase.getId())
            .cashSessionId(payer.session() != null ? payer.session().getId() : null)
            .createdBy(username)
            .createdAt(now)
            .build());

        if (payer.session() != null) {
            expectedCashCalculator.refresh(payer.session());
            cashSessionRepository.save(payer.session());
        }
        return tx;
    }
}
