-- One-time reconciliation of November and December 2026 with the bank statements of Bisa (01/10-07/12) and Altoke
-- (07/11-07/12), decided by Joaquín on 07/12/2026. Detail in specs/migration.md («Conciliación nov-dic 2026»).
--
-- Versioned 34.1 so it can be released alone on top of v1.14.0 (production is at V34) and still runs before V35.
--
-- Rule: what really happened but sits in the wrong account, amount or day is edited, with a note and updated_by;
-- what never happened is voided with a reason; what is missing is added. Nothing is deleted.
--
-- Applies only on the production data: if cash session #176 of 04/12/2026 does not exist (development and test
-- databases) nothing changes. If it was already applied by hand (the Anticipo Mami account with the opening balance
-- of this reconciliation exists), nothing changes either. Otherwise every row it touches must still have today's
-- values, or it fails and nothing changes (the deploy rolls back, specs/deploy.md; a psql run rolls back too).
--
-- Expected result with the data of 07/12/2026: Bisa 6,839.68 · Altoke 19,627.65 · Caja 6,069.30 (unchanged) ·
-- Efectivo 23,348.21 · Anticipo Mami 6,517.05 (what Mami still has to account for). Balances move by deltas.

-- Exactly one active movement with these values, or the whole migration fails.
CREATE FUNCTION pg_temp.reconcile_one_tx(label TEXT, p_type TEXT, p_source UUID, p_destination UUID,
                                         p_amount NUMERIC, p_description TEXT, p_session UUID,
                                         p_operation_date DATE)
RETURNS UUID LANGUAGE plpgsql AS $fn$
DECLARE
    found_ids UUID[];
BEGIN
    SELECT array_agg(t.id) INTO found_ids
    FROM financial_transactions t
    WHERE t.status = 'ACTIVO'
      AND t.type = p_type
      AND t.source_account_id = p_source
      AND t.destination_account_id IS NOT DISTINCT FROM p_destination
      AND t.amount = p_amount
      AND t.description LIKE p_description
      AND t.cash_session_id IS NOT DISTINCT FROM p_session
      AND (p_operation_date IS NULL OR t.operation_date = p_operation_date);
    IF coalesce(array_length(found_ids, 1), 0) <> 1 THEN
        RAISE EXCEPTION 'Conciliación nov-dic: se esperaba un movimiento «%» y hay %', label,
            coalesce(array_length(found_ids, 1), 0);
    END IF;
    RETURN found_ids[1];
END
$fn$;

DO $$
DECLARE
    note CONSTANT TEXT := 'Conciliación con el banco, dic-2026';
    actor CONSTANT TEXT := 'SYSTEM';
    caja UUID; bisa UUID; altoke UUID; efectivo UUID; anticipo UUID; mami UUID;
    s151 UUID; s155 UUID; s174 UUID; s176 UUID;
    cat_other_income UUID; cat_other_expense UUID; cat_owner UUID; cat_sales UUID;
    cat_surplus UUID; cat_shortage UUID; cat_shipping UUID;
    tx_174_withdrawal UUID; tx_174_surplus UUID; tx_174_power UUID; tx_176_withdrawal UUID;
    tx_155_surplus UUID; tx_151_loan UUID; tx_bisa_loan_back UUID; tx_altoke_112 UUID;
    s174_closed TIMESTAMPTZ; s155_closed TIMESTAMPTZ; s176_closed TIMESTAMPTZ;
    majue_payment UUID; sativa_h3_payment UUID; vikingos UUID; green_vibe UUID;
    vikingos_charge UUID; green_vibe_charge UUID;
    n INTEGER;
BEGIN
    SELECT id INTO s176 FROM cash_sessions WHERE session_number = 176 AND operation_date = DATE '2026-12-04';
    IF s176 IS NULL THEN
        RAISE NOTICE 'Conciliación nov-dic: no son los datos de producción; no se cambia nada';
        RETURN;
    END IF;
    -- Already applied by hand on production (psql, decided by Joaquín): Flyway then records it and changes nothing
    IF EXISTS (SELECT 1 FROM financial_accounts a
               JOIN financial_transactions t ON t.source_account_id = a.id AND t.type = 'SALDO_INICIAL'
               WHERE LOWER(a.name) = 'anticipo mami' AND a.deleted_at IS NULL AND t.notes = note) THEN
        RAISE NOTICE 'Conciliación nov-dic: ya estaba aplicada; no se cambia nada';
        RETURN;
    END IF;

    -- ---------------------------------------------------------------------------------------------------------
    -- 1. What it needs, with today's values
    -- ---------------------------------------------------------------------------------------------------------
    SELECT id INTO STRICT caja FROM financial_accounts WHERE is_cash_account AND deleted_at IS NULL;
    SELECT id INTO STRICT bisa FROM financial_accounts WHERE LOWER(name) = 'bisa' AND deleted_at IS NULL;
    SELECT id INTO STRICT altoke FROM financial_accounts WHERE LOWER(name) = 'altoke' AND deleted_at IS NULL;
    SELECT id INTO STRICT efectivo FROM financial_accounts WHERE LOWER(name) = 'efectivo' AND deleted_at IS NULL;
    IF EXISTS (SELECT 1 FROM financial_accounts WHERE LOWER(name) = 'anticipo mami' AND deleted_at IS NULL) THEN
        RAISE EXCEPTION 'Conciliación nov-dic: ya existe la cuenta Anticipo Mami';
    END IF;
    SELECT id INTO STRICT mami FROM creditors WHERE LOWER(name) = 'mami' AND status <> 'ELIMINADO';

    SELECT id INTO STRICT cat_other_income FROM financial_categories
        WHERE LOWER(name) = 'otro ingreso' AND type = 'INGRESO' AND deleted_at IS NULL;
    SELECT id INTO STRICT cat_other_expense FROM financial_categories
        WHERE LOWER(name) = 'otro gasto' AND type = 'GASTO' AND deleted_at IS NULL;
    SELECT id INTO STRICT cat_owner FROM financial_categories
        WHERE LOWER(name) = 'utilidad' AND type = 'GASTO' AND deleted_at IS NULL;
    SELECT id INTO STRICT cat_sales FROM financial_categories WHERE is_sales_default AND deleted_at IS NULL;
    SELECT id INTO STRICT cat_surplus FROM financial_categories WHERE system_key = 'CASH_SURPLUS' AND deleted_at IS NULL;
    SELECT id INTO STRICT cat_shortage FROM financial_categories WHERE system_key = 'CASH_SHORTAGE' AND deleted_at IS NULL;
    SELECT id INTO STRICT cat_shipping FROM financial_categories
        WHERE system_key = 'PURCHASE_SHIPPING' AND deleted_at IS NULL;

    SELECT id INTO s151 FROM cash_sessions
        WHERE session_number = 151 AND operation_date = DATE '2026-11-04' AND status = 'CERRADA';
    SELECT id, closed_at INTO s155, s155_closed FROM cash_sessions
        WHERE session_number = 155 AND operation_date = DATE '2026-11-09' AND status = 'CERRADA'
          AND total_sales_cash = 3138.50 AND total_sales_qr = 1233.00 AND expected_cash = 7336.60
          AND closing_amount = 7442.60 AND difference = 106.00;
    SELECT id, closed_at INTO s174, s174_closed FROM cash_sessions
        WHERE session_number = 174 AND operation_date = DATE '2026-12-01' AND status = 'CERRADA'
          AND expected_cash = 4848.30 AND closing_amount = 5255.30 AND difference = 407.00;
    SELECT closed_at INTO s176_closed FROM cash_sessions
        WHERE id = s176 AND status = 'CERRADA' AND total_sales_cash = 2924.00 AND total_sales_qr = 991.00
          AND expected_cash = 5639.70 AND closing_amount = 5639.70 AND difference = 0.00;
    IF s151 IS NULL OR s155 IS NULL OR s174 IS NULL OR s176_closed IS NULL THEN
        RAISE EXCEPTION 'Conciliación nov-dic: las cajas #151, #155, #174 o #176 no tienen los montos esperados';
    END IF;

    tx_174_withdrawal := pg_temp.reconcile_one_tx('retiro de la #174', 'TRANSFERENCIA', caja, bisa, 6000.00,
        'Retiro de caja a Bisa', s174, DATE '2026-12-01');
    tx_174_surplus := pg_temp.reconcile_one_tx('sobrante de la #174', 'INGRESO_MANUAL', caja, NULL, 407.00,
        'Sobrante al cierre de caja #174', s174, NULL);
    tx_174_power := pg_temp.reconcile_one_tx('segundo pago de luz', 'GASTO_MANUAL', caja, NULL, 615.40,
        'SEGUNDO PAGO DE LUZ%', s174, DATE '2026-12-01');
    IF NOT EXISTS (SELECT 1 FROM financial_transactions WHERE id = tx_174_power AND category_id = cat_owner) THEN
        RAISE EXCEPTION 'Conciliación nov-dic: el segundo pago de luz ya no está en Utilidad';
    END IF;
    tx_176_withdrawal := pg_temp.reconcile_one_tx('retiro de la #176', 'TRANSFERENCIA', caja, altoke, 2480.00,
        'Retiro de caja a Altoke', s176, DATE '2026-12-04');
    tx_155_surplus := pg_temp.reconcile_one_tx('sobrante de la #155', 'INGRESO_MANUAL', caja, NULL, 106.00,
        'Sobrante al cierre de caja #155', s155, NULL);
    tx_151_loan := pg_temp.reconcile_one_tx('préstamo de la #151', 'TRANSFERENCIA', caja, efectivo, 100.00,
        'Oficina Jorge', s151, DATE '2026-11-04');
    tx_bisa_loan_back := pg_temp.reconcile_one_tx('ingreso de 100 en Bisa', 'INGRESO_MANUAL', bisa, NULL, 100.00,
        '100 que se le pago a jorge%', NULL, DATE '2026-11-12');
    tx_altoke_112 := pg_temp.reconcile_one_tx('ingreso de 112 en Altoke', 'INGRESO_MANUAL', altoke, NULL, 112.00,
        'Ventas efectivo que eran QR', NULL, DATE '2026-11-18');

    -- The 16 orders of 01/12 that Mami paid from her advances and were loaded as paid from Bisa
    CREATE TEMPORARY TABLE reconcile_mami_payments (purchase_number VARCHAR(50) PRIMARY KEY, amount NUMERIC(12, 2),
                                                    payment_id UUID, transaction_id UUID, purchase_id UUID);
    INSERT INTO reconcile_mami_payments (purchase_number, amount) VALUES
        ('PED-000074', 658.00), ('PED-000070', 372.00), ('PED-000080', 551.00), ('PED-000060', 1394.50),
        ('PED-000077', 500.00), ('PED-000076', 372.00), ('PED-000081', 847.45), ('PED-000061', 460.00),
        ('PED-000054', 3585.00), ('PED-000062', 1350.00), ('PED-000020', 2587.50), ('PED-000027', 498.00),
        ('PED-000035', 1107.00), ('PED-000067', 1451.00), ('PED-000068', 616.00), ('PED-000069', 674.50);
    UPDATE reconcile_mami_payments m
    SET payment_id = pp.id, transaction_id = pp.financial_transaction_id, purchase_id = p.id
    FROM purchases p
    JOIN purchase_payments pp ON pp.purchase_id = p.id
    JOIN financial_transactions t ON t.id = pp.financial_transaction_id
    WHERE p.purchase_number = m.purchase_number AND p.status = 'REGISTRADO'
      AND pp.status = 'ACTIVO' AND pp.account_id = bisa AND pp.amount = m.amount
      AND pp.operation_date = DATE '2026-12-01'
      AND t.status = 'ACTIVO' AND t.source_account_id = bisa AND t.amount = m.amount;
    SELECT count(*) INTO n FROM reconcile_mami_payments WHERE payment_id IS NOT NULL;
    IF n <> 16 OR (SELECT count(DISTINCT payment_id) FROM reconcile_mami_payments) <> 16 THEN
        RAISE EXCEPTION 'Conciliación nov-dic: de los 16 pagos de Mami del 01/12 se encontraron %', n;
    END IF;

    SELECT pp.id INTO majue_payment FROM purchases p
    JOIN purchase_payments pp ON pp.purchase_id = p.id AND pp.status = 'ACTIVO'
    JOIN financial_transactions t ON t.id = pp.financial_transaction_id AND t.status = 'ACTIVO'
    WHERE p.purchase_number = 'PED-000088' AND pp.account_id = caja AND pp.amount = 430.00
      AND t.source_account_id = caja AND t.cash_session_id = s174;
    SELECT pp.id INTO sativa_h3_payment FROM purchases p
    JOIN purchase_payments pp ON pp.purchase_id = p.id AND pp.status = 'ACTIVO'
    JOIN financial_transactions t ON t.id = pp.financial_transaction_id AND t.status = 'ACTIVO'
    WHERE p.purchase_number = 'PED-H00003' AND p.paid_amount = 435.00
      AND pp.account_id = bisa AND pp.amount = 435.00 AND t.source_account_id = bisa;
    SELECT p.id, sc.id INTO vikingos, vikingos_charge FROM purchases p
    JOIN purchase_shipping_charges sc ON sc.purchase_id = p.id AND sc.status = 'ACTIVO'
    WHERE p.purchase_number = 'PED-000080' AND p.items_total = 551.00 AND p.shipping_cost = 30.00
      AND p.total_amount = 581.00 AND sc.creditor_id = mami AND sc.amount = 30.00;
    SELECT p.id, sc.id INTO green_vibe, green_vibe_charge FROM purchases p
    JOIN purchase_shipping_charges sc ON sc.purchase_id = p.id AND sc.status = 'ACTIVO'
    WHERE p.purchase_number = 'PED-000076' AND p.items_total = 372.00 AND p.shipping_cost = 25.00
      AND p.total_amount = 397.00 AND sc.creditor_id = mami AND sc.amount = 25.00;
    IF majue_payment IS NULL OR sativa_h3_payment IS NULL OR vikingos_charge IS NULL OR green_vibe_charge IS NULL THEN
        RAISE EXCEPTION 'Conciliación nov-dic: Majue PED-000088, Sativa PED-H00003 o los envíos de PED-000080 y '
            'PED-000076 no tienen los valores esperados';
    END IF;
    IF EXISTS (SELECT 1 FROM creditor_repayment_items i JOIN creditor_repayments cr ON cr.id = i.repayment_id
               WHERE cr.status = 'ACTIVO' AND i.shipping_charge_id IN (vikingos_charge, green_vibe_charge))
       OR EXISTS (SELECT 1 FROM financial_transactions WHERE status = 'ACTIVO' AND category_id = cat_shipping
                  AND purchase_id IN (vikingos, green_vibe)) THEN
        RAISE EXCEPTION 'Conciliación nov-dic: los envíos de PED-000080 o PED-000076 ya cambiaron';
    END IF;

    -- Sales: the two of 03/12 loaded in #176 and the two QR sales of 09/11 loaded as cash in #155
    CREATE TEMPORARY TABLE reconcile_sales (sale_number VARCHAR(50) PRIMARY KEY, session_id UUID, amount NUMERIC(12, 2),
                                            sale_id UUID, transaction_id UUID);
    INSERT INTO reconcile_sales (sale_number, session_id, amount) VALUES
        ('VTA-001183', s176, 2167.00), ('VTA-001184', s176, 131.00),
        ('VTA-000345', s155, 37.00), ('VTA-000374', s155, 47.00);
    UPDATE reconcile_sales r
    SET sale_id = s.id, transaction_id = t.id
    FROM sales s
    JOIN financial_transactions t ON t.sale_id = s.id AND t.status = 'ACTIVO' AND t.type = 'VENTA_INGRESO'
    WHERE s.sale_number = r.sale_number AND s.cash_session_id = r.session_id AND s.status = 'COMPLETADA'
      AND s.payment_method = 'EFECTIVO' AND s.total_amount = r.amount AND s.amount_cash = r.amount
      AND s.amount_qr = 0 AND s.amount_received >= r.amount AND s.credit_amount = 0
      AND t.source_account_id = caja AND t.amount = r.amount
      AND (SELECT count(*) FROM financial_transactions x WHERE x.sale_id = s.id AND x.status = 'ACTIVO') = 1;
    SELECT count(*) INTO n FROM reconcile_sales WHERE transaction_id IS NOT NULL;
    IF n <> 4 THEN
        RAISE EXCEPTION 'Conciliación nov-dic: de las 4 ventas a corregir se encontraron %', n;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM cash_no_attention_days WHERE no_attention_date = DATE '2026-12-03') THEN
        RAISE EXCEPTION 'Conciliación nov-dic: falta la marca «sin atención» del 03/12';
    END IF;

    -- ---------------------------------------------------------------------------------------------------------
    -- 2. Anticipo Mami: the money given to Mami to pay orders, and what she paid with it
    -- ---------------------------------------------------------------------------------------------------------
    INSERT INTO financial_accounts (name, color, initial_balance, current_balance, created_by)
    VALUES ('Anticipo Mami', '#B45309', 0.00, 0.00, actor)
    RETURNING id INTO anticipo;
    INSERT INTO financial_transactions (type, source_account_id, amount, transaction_date, operation_date,
                                        description, notes, created_by)
    VALUES ('SALDO_INICIAL', anticipo, 0.00, TIMESTAMPTZ '2026-11-23 20:00:00-04', DATE '2026-11-23',
            'Saldo inicial de apertura', note, actor);
    INSERT INTO financial_transactions (type, source_account_id, destination_account_id, amount, transaction_date,
                                        operation_date, description, notes, created_by)
    VALUES ('TRANSFERENCIA', bisa, anticipo, 6000.00, TIMESTAMPTZ '2026-11-23 20:29:00-04', DATE '2026-11-23',
            'Anticipo a Mami para pedidos', note, actor),
           ('TRANSFERENCIA', bisa, anticipo, 6000.00, TIMESTAMPTZ '2026-12-01 09:55:00-04', DATE '2026-12-01',
            'Anticipo a Mami para pedidos', note, actor),
           ('TRANSFERENCIA', bisa, anticipo, 6000.00, TIMESTAMPTZ '2026-12-05 12:20:00-04', DATE '2026-12-05',
            'Anticipo a Mami para pedidos', note, actor);

    -- The 6,000 taken from #174 on 01/12 went to pay Sativa through Mami, not to Bisa
    UPDATE financial_transactions
    SET destination_account_id = anticipo, description = 'Retiro de caja a Anticipo Mami',
        notes = left(concat_ws(' · ', notes, 'Efectivo para pagar a Sativa; antes figuraba depositado en Bisa, '
            || 'donde nunca entró. ' || note), 500),
        updated_by = actor, updated_at = CURRENT_TIMESTAMP
    WHERE id = tx_174_withdrawal;

    UPDATE purchase_payments pp SET account_id = anticipo
    FROM reconcile_mami_payments m WHERE pp.id = m.payment_id;
    UPDATE financial_transactions t
    SET source_account_id = anticipo,
        notes = left(concat_ws(' · ', t.notes, 'Lo pagó Mami del anticipo; antes figuraba desde Bisa. ' || note), 500),
        updated_by = actor, updated_at = CURRENT_TIMESTAMP
    FROM reconcile_mami_payments m WHERE t.id = m.transaction_id;
    INSERT INTO purchase_revisions (purchase_id, reason, changes, revised_by)
    SELECT m.purchase_id, note, 'Pago de Bs ' || replace(m.amount::TEXT, '.', ',') || ': Bisa → Anticipo Mami', actor
    FROM reconcile_mami_payments m;

    -- Majue PED-000088: Mami paid it from her advances; the cash never left #174
    UPDATE purchase_payments SET account_id = anticipo WHERE id = majue_payment;
    UPDATE financial_transactions t
    SET source_account_id = anticipo, cash_session_id = NULL,
        notes = left(concat_ws(' · ', t.notes, 'Lo pagó Mami del anticipo; antes figuraba desde la caja #174. '
            || note), 500),
        updated_by = actor, updated_at = CURRENT_TIMESTAMP
    FROM purchase_payments pp WHERE pp.id = majue_payment AND t.id = pp.financial_transaction_id;
    INSERT INTO purchase_revisions (purchase_id, reason, changes, revised_by)
    SELECT purchase_id, note, 'Pago de Bs 430,00: Caja (#174) → Anticipo Mami', actor
    FROM purchase_payments WHERE id = majue_payment;

    -- PED-000080 Vikingos: Mami paid 580 from her advances, shipping included; she is owed no shipping
    UPDATE purchase_shipping_charges
    SET status = 'ANULADO', voided_by = actor, voided_at = CURRENT_TIMESTAMP,
        void_reason = 'Mami pagó el envío con el anticipo: Bs 29,00 desde Anticipo Mami. ' || note
    WHERE id = vikingos_charge;
    INSERT INTO financial_transactions (type, source_account_id, category_id, amount, transaction_date, operation_date,
                                        description, notes, purchase_id, created_by)
    VALUES ('GASTO_MANUAL', anticipo, cat_shipping, 29.00, TIMESTAMPTZ '2026-12-01 17:46:00-04', DATE '2026-12-01',
            'Envío pedido PED-000080', note, vikingos, actor);
    UPDATE purchases SET shipping_cost = 29.00, total_amount = 580.00, updated_by = actor, updated_at = CURRENT_TIMESTAMP
    WHERE id = vikingos;
    INSERT INTO purchase_revisions (purchase_id, reason, changes, revised_by)
    VALUES (vikingos, note, 'Envío: Bs 30,00 (Mami) → Bs 29,00 (Anticipo Mami)', actor);

    -- PED-000076 Green Vibe: it had no shipping
    UPDATE purchase_shipping_charges
    SET status = 'ANULADO', voided_by = actor, voided_at = CURRENT_TIMESTAMP,
        void_reason = 'El pedido no tuvo envío (lo aclaró Mami). ' || note
    WHERE id = green_vibe_charge;
    UPDATE purchases SET shipping_cost = 0.00, total_amount = 372.00, updated_by = actor, updated_at = CURRENT_TIMESTAMP
    WHERE id = green_vibe;
    INSERT INTO purchase_revisions (purchase_id, reason, changes, revised_by)
    VALUES (green_vibe, note, 'Envío: Bs 25,00 (Mami) → Sin envío', actor);

    -- PED-H00003 Sativa (30/04): no record that it was paid; it waits until Sativa says something
    UPDATE financial_transactions t
    SET status = 'ANULADO', voided_by = actor, voided_at = CURRENT_TIMESTAMP,
        void_reason = 'Pedido de abril sin registro de pago; queda por pagar hasta que Sativa diga algo. ' || note,
        updated_by = actor, updated_at = CURRENT_TIMESTAMP
    FROM purchase_payments pp WHERE pp.id = sativa_h3_payment AND t.id = pp.financial_transaction_id;
    UPDATE purchase_payments
    SET status = 'ANULADO', voided_by = actor, voided_at = CURRENT_TIMESTAMP,
        void_reason = 'Pedido de abril sin registro de pago; queda por pagar hasta que Sativa diga algo. ' || note
    WHERE id = sativa_h3_payment;
    UPDATE purchases SET paid_amount = 0.00, updated_by = actor, updated_at = CURRENT_TIMESTAMP
    WHERE purchase_number = 'PED-H00003';

    -- ---------------------------------------------------------------------------------------------------------
    -- 3. Cash session #174 (01/12): Majue left it, so its real result is a 23 shortage, not a 407 surplus
    -- ---------------------------------------------------------------------------------------------------------
    UPDATE financial_transactions
    SET status = 'ANULADO', voided_by = actor, voided_at = CURRENT_TIMESTAMP,
        void_reason = 'El pago de Majue PED-000088 (Bs 430) no salió de la caja: el resultado real es un faltante '
            || 'de Bs 23. ' || note,
        updated_by = actor, updated_at = CURRENT_TIMESTAMP
    WHERE id = tx_174_surplus;
    INSERT INTO financial_transactions (type, source_account_id, category_id, amount, transaction_date, operation_date,
                                        description, notes, cash_session_id, created_by)
    VALUES ('GASTO_MANUAL', caja, cat_shortage, 23.00, s174_closed, DATE '2026-12-01',
            'Faltante al cierre de caja #174', note, s174, actor);
    UPDATE cash_sessions SET expected_cash = 5278.30, difference = -23.00 WHERE id = s174;

    -- The second power bill was loaded as an owner withdrawal
    UPDATE financial_transactions
    SET category_id = cat_other_expense,
        notes = left(concat_ws(' · ', notes, 'Antes en la categoría Utilidad. ' || note), 500),
        updated_by = actor, updated_at = CURRENT_TIMESTAMP
    WHERE id = tx_174_power;

    -- ---------------------------------------------------------------------------------------------------------
    -- 4. Cash session #176 (04/12) and the sales of 03/12
    -- ---------------------------------------------------------------------------------------------------------
    -- The 2,480 "to Altoke" was loaded to hide the shortage: 2,000 went to Efectivo on Wednesday 02/12
    UPDATE financial_transactions
    SET destination_account_id = efectivo, amount = 2000.00, description = 'Retiro de caja a Efectivo',
        notes = left(concat_ws(' · ', notes, 'Salió el miércoles 02/12, después del cierre de la #175; antes '
            || 'figuraba Bs 2.480 a Altoke, cargado para cubrir el faltante. ' || note), 500),
        updated_by = actor, updated_at = CURRENT_TIMESTAMP
    WHERE id = tx_176_withdrawal;

    -- VTA-001183 and VTA-001184 are the sales of 03/12, loaded on 04/12 as cash; 454 of them were paid by QR
    UPDATE sales s
    SET operation_date = DATE '2026-12-03'
    FROM reconcile_sales r WHERE s.id = r.sale_id AND r.session_id = s176;
    UPDATE financial_transactions t
    SET operation_date = DATE '2026-12-03',
        notes = left(concat_ws(' · ', t.notes, 'Venta del 03/12 cargada el 04/12. ' || note), 500),
        updated_by = actor, updated_at = CURRENT_TIMESTAMP
    FROM reconcile_sales r WHERE t.id = r.transaction_id AND r.session_id = s176;
    UPDATE sales
    SET payment_method = 'MIXTO', amount_cash = 1713.00, amount_qr = 454.00, amount_received = amount_received - 454.00
    WHERE id = (SELECT sale_id FROM reconcile_sales WHERE sale_number = 'VTA-001183');
    UPDATE financial_transactions SET amount = 1713.00
    WHERE id = (SELECT transaction_id FROM reconcile_sales WHERE sale_number = 'VTA-001183');
    INSERT INTO financial_transactions (type, source_account_id, category_id, amount, transaction_date, operation_date,
                                        description, notes, sale_id, cash_session_id, created_by)
    SELECT 'VENTA_INGRESO', altoke, t.category_id, 454.00, t.transaction_date, DATE '2026-12-03',
           'Venta #VTA-001183 (QR)', note, t.sale_id, t.cash_session_id, actor
    FROM financial_transactions t
    WHERE t.id = (SELECT transaction_id FROM reconcile_sales WHERE sale_number = 'VTA-001183');
    UPDATE cash_no_attention_days
    SET comment = 'Hubo atención: sus ventas se cargaron en la caja #176 y pasaron al 03/12 (' || note || ')'
    WHERE no_attention_date = DATE '2026-12-03';

    INSERT INTO financial_transactions (type, source_account_id, category_id, amount, transaction_date, operation_date,
                                        description, notes, cash_session_id, created_by)
    VALUES ('GASTO_MANUAL', caja, cat_shortage, 26.00, s176_closed, DATE '2026-12-04',
            'Faltante al cierre de caja #176', note, s176, actor);
    UPDATE cash_sessions
    SET total_sales_cash = 2470.00, total_sales_qr = 1445.00, expected_cash = 5665.70, difference = -26.00
    WHERE id = s176;

    -- ---------------------------------------------------------------------------------------------------------
    -- 5. Cash session #155 (09/11): VTA-000345 and VTA-000374 were paid by QR
    -- ---------------------------------------------------------------------------------------------------------
    UPDATE sales s
    SET payment_method = 'QR', amount_qr = s.total_amount, amount_cash = 0.00, amount_received = 0.00,
        change_given = 0.00
    FROM reconcile_sales r WHERE s.id = r.sale_id AND r.session_id = s155;
    UPDATE financial_transactions t
    SET source_account_id = altoke, description = 'Venta #' || r.sale_number || ' (QR)',
        notes = left(concat_ws(' · ', t.notes, 'Se cobró por QR (consta en Altoke); antes figuraba en efectivo. '
            || note), 500),
        updated_by = actor, updated_at = CURRENT_TIMESTAMP
    FROM reconcile_sales r WHERE t.id = r.transaction_id AND r.session_id = s155;
    UPDATE financial_transactions
    SET status = 'ANULADO', voided_by = actor, voided_at = CURRENT_TIMESTAMP,
        void_reason = 'Dos ventas cobradas por QR figuraban en efectivo: el sobrante real es Bs 190. ' || note,
        updated_by = actor, updated_at = CURRENT_TIMESTAMP
    WHERE id = tx_155_surplus;
    INSERT INTO financial_transactions (type, source_account_id, category_id, amount, transaction_date, operation_date,
                                        description, notes, cash_session_id, created_by)
    VALUES ('INGRESO_MANUAL', caja, cat_surplus, 190.00, s155_closed, DATE '2026-11-09',
            'Sobrante al cierre de caja #155', note, s155, actor);
    UPDATE cash_sessions
    SET total_sales_cash = 3054.50, total_sales_qr = 1317.00, expected_cash = 7252.60, difference = 190.00
    WHERE id = s155;

    -- ---------------------------------------------------------------------------------------------------------
    -- 6. Cash session #151 (04/11): the 100 lent from the drawer came back to Bisa on 12/11; it is no income
    -- ---------------------------------------------------------------------------------------------------------
    UPDATE financial_transactions
    SET destination_account_id = bisa, description = 'Préstamo desde la caja, devuelto a Bisa',
        notes = left(concat_ws(' · ', notes, 'Se prestó el 04/11 y lo devolvieron a Bisa el 12/11; antes figuraba '
            || 'como «Oficina Jorge», Caja → Efectivo. ' || note), 500),
        updated_by = actor, updated_at = CURRENT_TIMESTAMP
    WHERE id = tx_151_loan;
    UPDATE financial_transactions
    SET status = 'ANULADO', voided_by = actor, voided_at = CURRENT_TIMESTAMP,
        void_reason = 'Era la devolución del préstamo del 04/11, no un ingreso (el gasto de Jorge ya estaba en la '
            || 'caja #151). ' || note,
        updated_by = actor, updated_at = CURRENT_TIMESTAMP
    WHERE id = tx_bisa_loan_back;

    -- ---------------------------------------------------------------------------------------------------------
    -- 7. Bisa: what the statement has and the system did not
    -- ---------------------------------------------------------------------------------------------------------
    INSERT INTO financial_transactions (type, source_account_id, destination_account_id, category_id, amount,
                                        transaction_date, operation_date, description, notes, created_by)
    VALUES ('TRANSFERENCIA', bisa, efectivo, NULL, 500.00, TIMESTAMPTZ '2026-11-27 09:50:00-04', DATE '2026-11-27',
            'Préstamo Joaco', note, actor),
           ('TRANSFERENCIA', bisa, efectivo, NULL, 500.00, TIMESTAMPTZ '2026-11-29 14:00:00-04', DATE '2026-11-29',
            'Préstamo Joaco', note, actor),
           ('TRANSFERENCIA', bisa, efectivo, NULL, 500.00, TIMESTAMPTZ '2026-11-29 23:00:00-04', DATE '2026-11-29',
            'Préstamo Joaco', note, actor),
           ('TRANSFERENCIA', bisa, efectivo, NULL, 1500.00, TIMESTAMPTZ '2026-11-29 23:47:00-04', DATE '2026-11-29',
            'Préstamo Joaco', note, actor),
           ('INGRESO_MANUAL', bisa, NULL, cat_other_income, 56.22, TIMESTAMPTZ '2026-11-30 12:00:00-04',
            DATE '2026-11-30', 'Pago de Intereses', note, actor),
           ('GASTO_MANUAL', bisa, NULL, cat_other_expense, 7.31, TIMESTAMPTZ '2026-11-30 12:00:00-04',
            DATE '2026-11-30', 'Impuesto retenido', note, actor);

    -- ---------------------------------------------------------------------------------------------------------
    -- 8. Altoke
    -- ---------------------------------------------------------------------------------------------------------
    UPDATE financial_transactions
    SET status = 'ANULADO', voided_by = actor, voided_at = CURRENT_TIMESTAMP,
        void_reason = 'Se reemplaza por las ventas VTA-000345 y VTA-000374 pasadas a QR (84) y la venta QR sin '
            || 'registrar del 17/11 (22). ' || note,
        updated_by = actor, updated_at = CURRENT_TIMESTAMP
    WHERE id = tx_altoke_112;
    INSERT INTO financial_transactions (type, source_account_id, destination_account_id, category_id, amount,
                                        transaction_date, operation_date, description, notes, created_by)
    VALUES ('INGRESO_MANUAL', altoke, NULL, cat_sales, 22.00, TIMESTAMPTZ '2026-11-17 20:16:00-04', DATE '2026-11-17',
            'Venta QR sin registrar (cobro de las 20:16)', note, actor),
           ('INGRESO_MANUAL', altoke, NULL, cat_other_income, 12.82, TIMESTAMPTZ '2026-11-30 00:55:00-04',
            DATE '2026-11-30', 'Intereses Altoke', note, actor),
           ('TRANSFERENCIA', altoke, efectivo, NULL, 10.00, TIMESTAMPTZ '2026-11-27 11:00:00-04', DATE '2026-11-27',
            'Préstamo Joaco', note, actor),
           ('TRANSFERENCIA', altoke, efectivo, NULL, 1.67, TIMESTAMPTZ '2026-11-30 01:18:00-04', DATE '2026-11-30',
            'Préstamo Joaco', note, actor),
           ('TRANSFERENCIA', altoke, efectivo, NULL, 6.00, TIMESTAMPTZ '2026-12-04 02:16:00-04', DATE '2026-12-04',
            'Préstamo Joaco', note, actor),
           ('TRANSFERENCIA', altoke, efectivo, NULL, 13.50, TIMESTAMPTZ '2026-12-06 02:24:00-04', DATE '2026-12-06',
            'Préstamo Joaco', note, actor),
           ('INGRESO_MANUAL', altoke, NULL, cat_surplus, 29.00, TIMESTAMPTZ '2026-12-04 18:30:00-04', DATE '2026-12-04',
            'Cobros QR del 04/12 por encima de las ventas (VTA-001204 cobrada 200 por 170; VTA-001191, 205 por 206)',
            note, actor),
           ('INGRESO_MANUAL', altoke, NULL, cat_surplus, 28.00, TIMESTAMPTZ '2026-11-06 20:00:00-04', DATE '2026-11-06',
            'Diferencia de Altoke anterior al 07/11, sin extracto del banco', note, actor);

    -- ---------------------------------------------------------------------------------------------------------
    -- 9. Balances, by the deltas of everything above
    -- ---------------------------------------------------------------------------------------------------------
    -- Bisa: -18,000 advances + 17,023.95 payments moved - 6,000 deposit that never was + 435 Sativa + 100 loan
    --       back - 100 voided income - 3,000 loans + 56.22 - 7.31
    UPDATE financial_accounts SET current_balance = current_balance - 9492.14 WHERE id = bisa;
    -- Altoke: -2,480 + 454 + 84 - 112 + 22 + 12.82 - 31.17 + 29 + 28
    UPDATE financial_accounts SET current_balance = current_balance - 1993.35 WHERE id = altoke;
    -- Efectivo: -100 + 2,000 + 3,000 + 31.17
    UPDATE financial_accounts SET current_balance = current_balance + 4931.17 WHERE id = efectivo;
    -- Anticipo Mami: 18,000 + 6,000 - 17,023.95 - 430 - 29
    UPDATE financial_accounts SET current_balance = 6517.05 WHERE id = anticipo;
    -- Caja does not change: #174 +430 -407 -23, #176 +480 -454 -26, #155 -84 -106 +190, #151 0

    DROP TABLE reconcile_mami_payments;
    DROP TABLE reconcile_sales;
END
$$;

DROP FUNCTION pg_temp.reconcile_one_tx(TEXT, TEXT, UUID, UUID, NUMERIC, TEXT, UUID, DATE);
