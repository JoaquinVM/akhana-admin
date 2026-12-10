-- Inventory V2, work 3: bonuses and returns (COM-28, INV-22, INV-13, INV-16).

-- COM-28: a bonus line of a purchase comes free: cost 0, so it adds nothing to the total, the balance or the shipping
-- shares; it enters the stock at cost 0 when the purchase is delivered (INV-22)
ALTER TABLE purchase_items ADD COLUMN bonus BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE purchase_items ADD CONSTRAINT chk_purchase_items_bonus_free
    CHECK (NOT bonus OR (unit_cost = 0 AND subtotal = 0));

-- INV-16: what is returned to the supplier lowers what is owed for the purchase (balance = items - returned - paid)
ALTER TABLE purchases ADD COLUMN returned_amount NUMERIC(12, 2) NOT NULL DEFAULT 0 CHECK (returned_amount >= 0);

-- System categories (FIN-05): the money of a customer return leaves Caja as «Devolución» (INV-13); what a supplier
-- gives back enters an account as «Devolución de proveedor» (INV-16). A category with the same name becomes the system one
ALTER TABLE financial_categories DROP CONSTRAINT chk_financial_categories_system_key;
ALTER TABLE financial_categories ADD CONSTRAINT chk_financial_categories_system_key
    CHECK (system_key IN ('PURCHASE_PAYMENT', 'PURCHASE_SHIPPING', 'CASH_SURPLUS', 'CASH_SHORTAGE',
                          'THIRD_PARTY_PAYMENT', 'CUSTOMER_RETURN', 'SUPPLIER_REFUND'));

UPDATE financial_categories SET system_key = 'CUSTOMER_RETURN'
WHERE id = (SELECT id FROM financial_categories
            WHERE LOWER(name) = 'devolución' AND type = 'GASTO' AND deleted_at IS NULL AND system_key IS NULL
            ORDER BY created_at LIMIT 1);
INSERT INTO financial_categories (name, type, color, system_key)
SELECT 'Devolución', 'GASTO', '#B45309', 'CUSTOMER_RETURN'
WHERE NOT EXISTS (SELECT 1 FROM financial_categories WHERE system_key = 'CUSTOMER_RETURN');

UPDATE financial_categories SET system_key = 'SUPPLIER_REFUND'
WHERE id = (SELECT id FROM financial_categories
            WHERE LOWER(name) = 'devolución de proveedor' AND type = 'INGRESO' AND deleted_at IS NULL
              AND system_key IS NULL
            ORDER BY created_at LIMIT 1);
INSERT INTO financial_categories (name, type, color, system_key)
SELECT 'Devolución de proveedor', 'INGRESO', '#0E7490', 'SUPPLIER_REFUND'
WHERE NOT EXISTS (SELECT 1 FROM financial_categories WHERE system_key = 'SUPPLIER_REFUND');

-- INV-13: a customer return at the POS, without looking for the sale. Its money leaves Caja (a movement that points
-- back here) and its product either goes back to sale (restock) or is waste; voided only while its session is open
CREATE SEQUENCE customer_return_number_seq START 1;
CREATE TABLE customer_returns (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    return_number VARCHAR(20) NOT NULL UNIQUE,
    client_request_id UUID,
    cash_session_id UUID NOT NULL REFERENCES cash_sessions(id),
    -- CAJ-11: the day of its session, the one it subtracts from in «Ventas por día»
    operation_date DATE NOT NULL,
    product_id UUID NOT NULL REFERENCES products(id),
    product_name VARCHAR(150) NOT NULL,
    product_code VARCHAR(50),
    -- In the product's base unit: units, or kilos with 3 decimals (CAT-14)
    quantity NUMERIC(12, 3) NOT NULL CHECK (quantity > 0),
    amount NUMERIC(12, 2) NOT NULL CHECK (amount > 0),
    restock BOOLEAN NOT NULL,
    comment VARCHAR(500),
    status VARCHAR(20) NOT NULL CHECK (status IN ('ACTIVO', 'ANULADO')),
    created_by VARCHAR(100) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    voided_by VARCHAR(100),
    voided_at TIMESTAMP WITH TIME ZONE,
    void_reason VARCHAR(500),
    CONSTRAINT chk_customer_returns_voided CHECK ((status = 'ANULADO') = (voided_at IS NOT NULL))
);
CREATE UNIQUE INDEX ux_customer_returns_client_request_id ON customer_returns (client_request_id)
    WHERE client_request_id IS NOT NULL;
CREATE INDEX idx_customer_returns_session ON customer_returns (cash_session_id);
CREATE INDEX idx_customer_returns_day ON customer_returns (operation_date) WHERE status = 'ACTIVO';

ALTER TABLE financial_transactions ADD COLUMN customer_return_id UUID REFERENCES customer_returns(id);
CREATE UNIQUE INDEX uq_financial_tx_customer_return ON financial_transactions (customer_return_id)
    WHERE customer_return_id IS NOT NULL;

-- INV-16: a return to the supplier, tied to a delivered purchase. Its amount (what the returned part cost, without
-- shipping) first lowers the balance; what was already paid becomes a credit with the supplier (taken by its next
-- purchase as a «Saldo a favor» payment) or money given back into an account
CREATE SEQUENCE supplier_return_number_seq START 1;
CREATE TABLE supplier_returns (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    return_number VARCHAR(20) NOT NULL UNIQUE,
    client_request_id UUID,
    purchase_id UUID NOT NULL REFERENCES purchases(id),
    supplier_id UUID NOT NULL REFERENCES suppliers(id),
    amount NUMERIC(12, 2) NOT NULL CHECK (amount >= 0),
    balance_amount NUMERIC(12, 2) NOT NULL CHECK (balance_amount >= 0),
    credit_amount NUMERIC(12, 2) NOT NULL CHECK (credit_amount >= 0),
    refund_amount NUMERIC(12, 2) NOT NULL CHECK (refund_amount >= 0),
    refund_account_id UUID REFERENCES financial_accounts(id),
    comment VARCHAR(500),
    status VARCHAR(20) NOT NULL CHECK (status IN ('ACTIVO', 'ANULADO')),
    created_by VARCHAR(100) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    voided_by VARCHAR(100),
    voided_at TIMESTAMP WITH TIME ZONE,
    void_reason VARCHAR(500),
    CONSTRAINT chk_supplier_returns_split CHECK (balance_amount + credit_amount + refund_amount = amount),
    CONSTRAINT chk_supplier_returns_refund CHECK ((refund_amount > 0) = (refund_account_id IS NOT NULL)),
    CONSTRAINT chk_supplier_returns_voided CHECK ((status = 'ANULADO') = (voided_at IS NOT NULL))
);
CREATE UNIQUE INDEX ux_supplier_returns_client_request_id ON supplier_returns (client_request_id)
    WHERE client_request_id IS NOT NULL;
CREATE INDEX idx_supplier_returns_purchase ON supplier_returns (purchase_id);
CREATE INDEX idx_supplier_returns_supplier ON supplier_returns (supplier_id) WHERE status = 'ACTIVO';

-- What left of each line, in base units, and what that part cost (its share of the line's subtotal)
CREATE TABLE supplier_return_items (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    supplier_return_id UUID NOT NULL REFERENCES supplier_returns(id),
    purchase_item_id UUID NOT NULL REFERENCES purchase_items(id),
    product_id UUID NOT NULL REFERENCES products(id),
    product_name VARCHAR(150) NOT NULL,
    product_code VARCHAR(50),
    base_quantity NUMERIC(12, 3) NOT NULL CHECK (base_quantity > 0),
    amount NUMERIC(12, 2) NOT NULL CHECK (amount >= 0)
);
CREATE INDEX idx_supplier_return_items_return ON supplier_return_items (supplier_return_id);
CREATE INDEX idx_supplier_return_items_line ON supplier_return_items (purchase_item_id);

ALTER TABLE financial_transactions ADD COLUMN supplier_return_id UUID REFERENCES supplier_returns(id);
CREATE UNIQUE INDEX uq_financial_tx_supplier_return ON financial_transactions (supplier_return_id)
    WHERE supplier_return_id IS NOT NULL;

-- INV-16: a credit with the supplier pays part of its next purchase; it moves no money (no account, no person)
ALTER TABLE purchase_payments ADD COLUMN supplier_credit BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE purchase_payments DROP CONSTRAINT chk_purchase_payments_one_source;
ALTER TABLE purchase_payments ADD CONSTRAINT chk_purchase_payments_one_source
    CHECK (NOT (account_id IS NOT NULL AND creditor_id IS NOT NULL)
           AND (historical_import_id IS NOT NULL
                OR (supplier_credit AND account_id IS NULL AND creditor_id IS NULL)
                OR (NOT supplier_credit AND (account_id IS NULL) <> (creditor_id IS NULL))));

-- INV-02: the new rows of the kardex, each pointing to its return
ALTER TABLE stock_movements DROP CONSTRAINT stock_movements_type_check;
ALTER TABLE stock_movements ADD CONSTRAINT stock_movements_type_check
    CHECK (type IN ('INITIAL_LOAD', 'PURCHASE', 'PURCHASE_REVERSAL', 'PURCHASE_CORRECTION', 'SALE', 'AT_COST_SALE',
                    'CONSUMPTION', 'SALE_VOID', 'CONSUMPTION_VOID', 'COUNT_ADJUSTMENT', 'ADJUSTMENT', 'AVERAGE_RESET',
                    'CUSTOMER_RETURN', 'CUSTOMER_RETURN_VOID', 'SUPPLIER_RETURN', 'SUPPLIER_RETURN_VOID'));
ALTER TABLE stock_movements ADD COLUMN customer_return_id UUID REFERENCES customer_returns(id);
ALTER TABLE stock_movements ADD COLUMN supplier_return_item_id UUID REFERENCES supplier_return_items(id);
CREATE INDEX idx_stock_movements_customer_return ON stock_movements (customer_return_id)
    WHERE customer_return_id IS NOT NULL;
CREATE INDEX idx_stock_movements_supplier_return_item ON stock_movements (supplier_return_item_id)
    WHERE supplier_return_item_id IS NOT NULL;
