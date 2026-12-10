-- INV-04, INV-19: the parameters of the suggested minimum and of Para pedir, one row, changed on screen with who and
-- when. Days of sales the daily sale is taken from, days of sales kept as a cushion, days a supplier takes when it has
-- no delivered purchase yet, and days of sales an order covers beyond the minimum
CREATE TABLE inventory_settings (
    id SMALLINT PRIMARY KEY CHECK (id = 1),
    sales_window_days INTEGER NOT NULL CHECK (sales_window_days BETWEEN 7 AND 365),
    safety_days INTEGER NOT NULL CHECK (safety_days BETWEEN 0 AND 90),
    default_lead_days INTEGER NOT NULL CHECK (default_lead_days BETWEEN 0 AND 90),
    order_cover_days INTEGER NOT NULL CHECK (order_cover_days BETWEEN 0 AND 180),
    updated_by VARCHAR(100),
    updated_at TIMESTAMP WITH TIME ZONE
);
INSERT INTO inventory_settings (id, sales_window_days, safety_days, default_lead_days, order_cover_days)
VALUES (1, 60, 7, 7, 14);

-- INV-04: the minimum fixed by hand. Every change is a new row with who and when; the last one of a product is in
-- force, and one with a NULL minimum goes back to the suggested one. Kept apart from products so that saving a product
-- never writes over it
CREATE TABLE product_minimum_changes (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    seq BIGINT GENERATED ALWAYS AS IDENTITY UNIQUE,
    product_id UUID NOT NULL REFERENCES products(id),
    minimum_quantity NUMERIC(14, 3) CHECK (minimum_quantity >= 0),
    changed_by VARCHAR(100) NOT NULL,
    changed_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX idx_product_minimum_changes_product ON product_minimum_changes(product_id, seq DESC);

-- INV-17: a cyclic count lists the products the day proposed to count, kept as they were when it started
ALTER TABLE stock_counts ADD COLUMN cyclic BOOLEAN NOT NULL DEFAULT FALSE;
CREATE TABLE stock_count_planned_products (
    stock_count_id UUID NOT NULL REFERENCES stock_counts(id),
    product_id UUID NOT NULL REFERENCES products(id),
    PRIMARY KEY (stock_count_id, product_id)
);
