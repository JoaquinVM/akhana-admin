package com.akhana.akhana_admin.service.impl;

import com.akhana.akhana_admin.dto.*;
import com.akhana.akhana_admin.exception.ResourceNotFoundException;
import com.akhana.akhana_admin.model.*;
import com.akhana.akhana_admin.repository.InventorySettingsRepository;
import com.akhana.akhana_admin.repository.ProductMinimumChangeRepository;
import com.akhana.akhana_admin.repository.ProductRepository;
import com.akhana.akhana_admin.repository.PurchaseRepository;
import com.akhana.akhana_admin.repository.ReplenishmentRepository;
import com.akhana.akhana_admin.service.PurchaseService;
import com.akhana.akhana_admin.service.ReplenishmentService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.*;

/**
 * INV-04, INV-19: the minimum of each product, its parameters and Para pedir, which arms a pending purchase with the
 * costs of the system and the message for the supplier.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ReplenishmentServiceImpl implements ReplenishmentService {

    static final String NOT_CONTROLLED = "'%s' no controla stock: no tiene mínimo.";
    static final String NEGATIVE_MINIMUM = "El mínimo no puede ser negativo.";
    static final String MINIMUM_DECIMALS = "El mínimo de '%s' admite hasta 3 decimales.";
    static final String MINIMUM_WHOLE = "El mínimo de '%s' debe ser entero: se vende por unidad.";
    static final String OTHER_SUPPLIER = "'%s' es de otro proveedor.";
    static final String REPEATED_PRODUCT = "'%s' está dos veces en el pedido.";
    static final String PACKAGE_GONE = "El empaque '%s' de '%s' ya no está disponible.";
    static final String ORDER_COMMENT = "Armado desde Para pedir.";
    static final String NO_SUPPLIER = "Sin proveedor";

    private static final BigDecimal ZERO_QTY = BigDecimal.ZERO.setScale(3);
    private static final BigDecimal ZERO_MONEY = BigDecimal.ZERO.setScale(2);

    private final StockMinimums minimums;
    private final ProductRepository productRepository;
    private final PurchaseRepository purchaseRepository;
    private final ReplenishmentRepository replenishmentRepository;
    private final ProductMinimumChangeRepository minimumChangeRepository;
    private final InventorySettingsRepository settingsRepository;
    private final PurchaseService purchaseService;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    // ---------------------------------------------------------------------------------------------------------------
    // Parameters and minimum by hand (INV-04)

    @Override
    @Transactional(readOnly = true)
    public InventorySettingsResponse getSettings() {
        return InventorySettingsResponse.from(minimums.settings());
    }

    @Override
    public InventorySettingsResponse updateSettings(InventorySettingsRequest request, String username) {
        InventorySettings settings = minimums.settings();
        settings.setSalesWindowDays(request.salesWindowDays());
        settings.setSafetyDays(request.safetyDays());
        settings.setDefaultLeadDays(request.defaultLeadDays());
        settings.setOrderCoverDays(request.orderCoverDays());
        settings.setUpdatedBy(username);
        settings.setUpdatedAt(Instant.now(clock));
        return InventorySettingsResponse.from(settingsRepository.save(settings));
    }

    @Override
    public StockMinimumResponse setMinimum(UUID productId, StockMinimumRequest request, String username) {
        Product product = productRepository.findById(productId)
            .orElseThrow(() -> new ResourceNotFoundException("Producto no encontrado con ID: " + productId));
        if (product.isSpecial() || !product.isStockControlled()) {
            throw new IllegalArgumentException(String.format(NOT_CONTROLLED, product.getName()));
        }
        BigDecimal minimum = request != null ? request.minimum() : null;
        if (minimum != null) {
            if (minimum.signum() < 0) {
                throw new IllegalArgumentException(NEGATIVE_MINIMUM);
            }
            if (minimum.stripTrailingZeros().scale() > 3) {
                throw new IllegalArgumentException(String.format(MINIMUM_DECIMALS, product.getName()));
            }
            if (product.getSaleUnit() != SaleUnit.KILOGRAM && minimum.stripTrailingZeros().scale() > 0) {
                throw new IllegalArgumentException(String.format(MINIMUM_WHOLE, product.getName()));
            }
            minimum = minimum.setScale(3);
        }
        ProductMinimumChange change = minimumChangeRepository.saveAndFlush(ProductMinimumChange.builder()
            .productId(productId)
            .minimumQuantity(minimum)
            .changedBy(username)
            .changedAt(Instant.now(clock))
            .build());
        StockMinimums.Minimum current = minimums.snapshot().minimumOf(product);
        return new StockMinimumResponse(productId, current.suggested(), current.manual(), current.minimum(),
            change.getChangedBy(), change.getChangedAt());
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Para pedir (INV-19)

    @Override
    @Transactional(readOnly = true)
    public ReorderResponse getReorder() {
        StockMinimums.Snapshot snapshot = minimums.snapshot();
        Map<UUID, UUID> lastPackages = new HashMap<>();
        for (Object[] row : replenishmentRepository.lastPurchasePackages()) {
            if (row[1] != null) {
                lastPackages.put((UUID) row[0], (UUID) row[1]);
            }
        }
        Map<UUID, List<ReorderResponse.Row>> bySupplier = new LinkedHashMap<>();
        Map<UUID, Supplier> suppliers = new HashMap<>();
        int count = 0;
        for (Below below : belowMinimum(snapshot)) {
            Product p = below.product();
            BigDecimal quantity = snapshot.orderQuantity(p, below.minimum(), below.available());
            ProductPresentation pack = activePackage(p, lastPackages.get(p.getId()));
            BigDecimal packages = null;
            BigDecimal unitCost = baseCost(p);
            BigDecimal ordered = quantity;
            if (pack != null) {
                packages = quantity.divide(pack.getBaseQuantity(), 0, RoundingMode.CEILING);
                ordered = packages.multiply(pack.getBaseQuantity()).setScale(3, RoundingMode.HALF_UP);
                unitCost = packageCost(p, pack);
            }
            BigDecimal lineQuantity = packages != null ? packages : ordered;
            ReorderResponse.Row row = new ReorderResponse.Row(p.getId(), p.getCode(), p.getName(), p.getSaleUnit(),
                below.stock(), below.incoming(), below.minimum().minimum(), below.minimum().suggested(),
                below.minimum().isManual(), below.minimum().dailySales(), ordered,
                pack != null ? new ReorderResponse.OrderPackage(pack.getId(), pack.getName(), pack.getBaseQuantity()) : null,
                packages, unitCost, lineQuantity.multiply(unitCost).setScale(2, RoundingMode.HALF_UP),
                InventoryServiceImpl.packagesOf(p));
            UUID supplierId = p.getSupplier() != null ? p.getSupplier().getId() : null;
            if (supplierId != null) {
                suppliers.putIfAbsent(supplierId, p.getSupplier());
            }
            bySupplier.computeIfAbsent(supplierId, k -> new ArrayList<>()).add(row);
            count++;
        }
        List<ReorderResponse.SupplierGroup> groups = new ArrayList<>();
        for (Map.Entry<UUID, List<ReorderResponse.Row>> entry : bySupplier.entrySet()) {
            Supplier supplier = entry.getKey() != null ? suppliers.get(entry.getKey()) : null;
            BigDecimal total = entry.getValue().stream().map(ReorderResponse.Row::estimatedSubtotal)
                .reduce(ZERO_MONEY, BigDecimal::add);
            groups.add(new ReorderResponse.SupplierGroup(entry.getKey(),
                supplier != null ? supplier.getName() : NO_SUPPLIER,
                supplier != null ? supplier.getPhone() : null,
                supplier != null ? whatsappPhone(supplier.getPhone()) : null,
                snapshot.leadDaysOf(entry.getKey()), snapshot.leadMeasured(entry.getKey()), total, entry.getValue()));
        }
        // By supplier name; the products without supplier at the end
        groups.sort(Comparator.comparing((ReorderResponse.SupplierGroup g) -> g.supplierId() == null)
            .thenComparing(g -> g.supplierName().toLowerCase(Locale.ROOT)));
        return new ReorderResponse(InventorySettingsResponse.from(snapshot.settings()), count, groups);
    }

    @Override
    @Transactional(readOnly = true)
    public int countBelowMinimum() {
        return belowMinimum(minimums.snapshot()).size();
    }

    /** A product that controls its stock, active, with stock + on its way under its minimum (a minimum of 0: never). */
    record Below(Product product, StockMinimums.Minimum minimum, BigDecimal stock, BigDecimal incoming,
                 BigDecimal available) {
    }

    List<Below> belowMinimum(StockMinimums.Snapshot snapshot) {
        Map<UUID, BigDecimal> incoming = new HashMap<>();
        for (Object[] row : purchaseRepository.sumIncoming(PurchaseStatus.ANULADO, DeliveryStatus.PENDIENTE)) {
            incoming.put((UUID) row[0], (BigDecimal) row[1]);
        }
        List<Below> below = new ArrayList<>();
        for (Product p : productRepository.findByStatusNotOrderByNameAsc(ProductStatus.ELIMINADO)) {
            if (p.getStatus() != ProductStatus.ACTIVO
                || !InventoryServiceImpl.CONTROLLED.equals(InventoryServiceImpl.statusOf(p))) {
                continue;
            }
            StockMinimums.Minimum minimum = snapshot.minimumOf(p);
            BigDecimal stock = Objects.requireNonNullElse(p.getStockQuantity(), ZERO_QTY);
            BigDecimal onItsWay = incoming.getOrDefault(p.getId(), ZERO_QTY);
            BigDecimal available = stock.add(onItsWay);
            if (minimum.minimum().signum() > 0 && available.compareTo(minimum.minimum()) < 0) {
                below.add(new Below(p, minimum, stock, onItsWay, available));
            }
        }
        return below;
    }

    /** INV-19: the package of the last purchase, if it is still an active package of the product. */
    private static ProductPresentation activePackage(Product product, UUID packageId) {
        if (packageId == null) {
            return null;
        }
        return product.getPresentations().stream()
            .filter(pp -> pp.isActive() && packageId.equals(pp.getId()))
            .findFirst().orElse(null);
    }

    /** INV-06, INV-07: the cost a purchase line proposes per base unit: the supplier's last price, or the last cost. */
    private static BigDecimal baseCost(Product product) {
        BigDecimal cost = product.registeredPurchaseCost();
        return cost != null ? cost.setScale(2, RoundingMode.HALF_UP) : ZERO_MONEY;
    }

    /** COM-29: the cost of one package, its equivalence × the cost per base unit, to the cent. */
    private static BigDecimal packageCost(Product product, ProductPresentation pack) {
        return pack.getBaseQuantity().multiply(baseCost(product)).setScale(2, RoundingMode.HALF_UP);
    }

    // No transaction of its own: the purchase is registered in its own one, so a retry with the same id gets it back
    // (COM-27, ClientRequestRetry), as POST /api/purchases does
    @Override
    @Transactional(propagation = Propagation.SUPPORTS)
    public ReorderPurchaseResponse orderFromSupplier(ReorderPurchaseRequest request, String username) {
        // Read only: the products, their packages and costs, and the supplier's phone
        Prepared prepared = transactionTemplate.execute(status -> prepare(request));
        PurchaseResponse saved = purchaseService.registerEstimatedPurchase(prepared.request(), username);
        String message = message(saved);
        return new ReorderPurchaseResponse(saved.id(), saved.purchaseNumber(), saved.supplierName(), message,
            prepared.whatsappPhone() != null ? whatsappUrl(prepared.whatsappPhone(), message) : null);
    }

    private record Prepared(PurchaseRequest request, String whatsappPhone) {
    }

    private Prepared prepare(ReorderPurchaseRequest request) {
        if (request.lines() == null || request.lines().isEmpty()) {
            throw new IllegalArgumentException("Elige al menos un producto para pedir.");
        }
        Set<UUID> seen = new HashSet<>();
        List<PurchaseItemRequest> items = new ArrayList<>();
        String phone = null;
        for (ReorderPurchaseRequest.Line line : request.lines()) {
            Product product = productRepository.findById(line.productId())
                .orElseThrow(() -> new ResourceNotFoundException("Producto no encontrado con ID: " + line.productId()));
            if (product.getSupplier() == null || !product.getSupplier().getId().equals(request.supplierId())) {
                throw new IllegalArgumentException(String.format(OTHER_SUPPLIER, product.getName()));
            }
            phone = whatsappPhone(product.getSupplier().getPhone());
            if (!seen.add(product.getId())) {
                throw new IllegalArgumentException(String.format(REPEATED_PRODUCT, product.getName()));
            }
            BigDecimal unitCost = baseCost(product);
            if (line.presentationId() != null) {
                ProductPresentation pack = product.getPresentations().stream()
                    .filter(pp -> line.presentationId().equals(pp.getId()))
                    .findFirst()
                    .orElseThrow(() -> new ResourceNotFoundException("Empaque no encontrado con ID: " + line.presentationId()));
                if (!pack.isActive()) {
                    throw new IllegalArgumentException(String.format(PACKAGE_GONE, pack.getName(), product.getName()));
                }
                unitCost = packageCost(product, pack);
            }
            items.add(new PurchaseItemRequest(product.getId(), line.quantity(), unitCost, false, null, null,
                line.presentationId()));
        }
        return new Prepared(new PurchaseRequest(request.supplierId(), null, items, BigDecimal.ZERO, null, false,
            ORDER_COMMENT, DeliveryType.EN_TIENDA, DeliveryStatus.PENDIENTE, null, null, null, null,
            request.clientRequestId()), phone);
    }

    /** INV-19: the message for the supplier, one line per product with what to send. */
    static String message(PurchaseResponse purchase) {
        StringBuilder text = new StringBuilder("Hola, te escribo de Akhana. Quisiera hacer este pedido:");
        for (PurchaseItemResponse item : purchase.items()) {
            text.append("\n- ").append(item.productName()).append(": ").append(quantityText(item));
        }
        return text.append("\nGracias.").toString();
    }

    private static String quantityText(PurchaseItemResponse item) {
        if (item.presentationName() != null) {
            return StoreFormat.number(item.quantity(), 0) + " " + item.presentationName();
        }
        if (item.saleUnit() == SaleUnit.KILOGRAM) {
            return StoreFormat.number(item.quantity(), 3) + " kg";
        }
        BigDecimal units = item.quantity().setScale(0, RoundingMode.HALF_UP);
        return StoreFormat.number(units, 0) + (units.compareTo(BigDecimal.ONE) == 0 ? " unidad" : " unidades");
    }

    /**
     * Decision D10: the phone as WhatsApp takes it: only its digits, and a Bolivian cell phone (8 digits starting
     * with 6 or 7) with 591 in front. Anything else is no phone, and the message is copied.
     */
    static String whatsappPhone(String phone) {
        if (phone == null) {
            return null;
        }
        String digits = phone.replaceAll("\\D", "");
        if (digits.length() == 11 && digits.startsWith("591")) {
            digits = digits.substring(3);
        }
        if (digits.length() == 8 && (digits.charAt(0) == '6' || digits.charAt(0) == '7')) {
            return "591" + digits;
        }
        return null;
    }

    static String whatsappUrl(String phone, String message) {
        return "https://wa.me/" + phone + "?text=" + URLEncoder.encode(message, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
