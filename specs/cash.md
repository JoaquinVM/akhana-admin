# Cash Management Specification

## Purpose

Permite la administración integral de sesiones de caja compartida en el punto de venta, controlando aperturas con monto inicial, registro concurrente de ventas asociadas a la sesión activa, arqueo por denominaciones monetarias (cortes de billetes y monedas en caja y reserva), cálculo de diferencias frente al efectivo esperado y consulta detallada del historial de cajas.

## Requirements

### Requirement: Regla de sesión única de caja abierta
El sistema SHALL permitir únicamente una sesión de caja con estado `ABIERTA` de forma simultánea en toda la aplicación.

#### Scenario: Intento de apertura cuando ya existe una caja abierta
- **WHEN** un usuario intenta abrir una nueva caja y ya existe una sesión en estado `ABIERTA`
- **THEN** el sistema rechaza la solicitud con un mensaje de error indicando que ya existe una caja activa compartida

#### Scenario: Aperturas simultáneas (T-06, T-14)
- **WHEN** dos usuarios abren caja al mismo tiempo y no había ninguna abierta
- **THEN** solo una apertura se registra (bloqueo de apertura e índice único parcial de caja `ABIERTA` en la base) y la otra recibe el mismo mensaje de caja ya abierta. La base tampoco permite dos cajas con el mismo día (CAJ-12)

### Requirement: Apertura de caja con monto inicial y comentario opcional
El sistema SHALL registrar la apertura de una nueva sesión de caja requiriendo obligatoriamente un monto inicial mayor o igual a cero y permitiendo opcionalmente un comentario de apertura.

#### Scenario: Apertura exitosa con datos válidos
- **WHEN** el usuario ingresa un monto inicial de 150.00 Bs y confirma la apertura
- **THEN** el sistema registra la sesión con estado `ABIERTA`, fecha y hora actual, el usuario autenticado como responsable de apertura, y la almacena en el sistema

#### Scenario: Apertura con comentario de apertura
- **WHEN** el usuario ingresa monto inicial y añade un comentario "Inicio de turno de fin de semana con sencillo"
- **THEN** el sistema almacena el comentario asociado a la información de apertura

### Requirement: Caja inicial propuesta desde el cierre anterior (CAJ-10)
El sistema SHALL proponer como monto inicial de la apertura el monto de cierre de la última caja cerrada y SHALL exigir, validado en el servidor, un comentario de apertura cuando el monto inicial ingresado difiera de ese cierre.

#### Scenario: Propuesta de monto inicial
- **WHEN** la última caja cerrada (#7) cerró con 245.50 Bs y el usuario abre el modal de apertura
- **THEN** el monto inicial aparece con 245.50 Bs y se indica que viene del cierre de la caja #7

#### Scenario: Apertura con el monto propuesto
- **WHEN** el usuario abre la caja con 245.50 Bs sin comentario
- **THEN** la caja se abre normalmente

#### Scenario: Monto cambiado sin comentario
- **WHEN** el usuario cambia el monto a 200.00 Bs y deja el comentario vacío o solo con espacios
- **THEN** el sistema rechaza la apertura con «El monto inicial es distinto al cierre de la caja anterior (Bs 245.50). Indique el motivo en el comentario de apertura.»

#### Scenario: Monto cambiado con comentario
- **WHEN** el usuario cambia el monto a 200.00 Bs con el comentario «Se depositaron 45.50»
- **THEN** la caja se abre con 200.00 Bs y guarda el comentario

#### Scenario: Primera caja del sistema
- **WHEN** no existe ninguna caja cerrada
- **THEN** se propone 0.00 Bs y el comentario sigue siendo opcional para cualquier monto

### Requirement: Vinculación obligatoria de ventas a la caja activa
El sistema SHALL vincular cualquier venta registrada a la sesión de caja actualmente abierta, conservando la referencia al usuario que ejecutó la transacción, actualizando los saldos de efectivo y QR según el método de pago (incluyendo pagos mixtos), y permitiendo generar transacciones de tipo `ANULACIÓN` que revierten los saldos de la sesión abierta. No se permitirá registrar ventas si no hay una caja abierta.

#### Scenario: Registro de venta con caja abierta
- **WHEN** un usuario autorizado registra una venta por 45.00 Bs mientras la caja está `ABIERTA`
- **THEN** la venta se asocia automáticamente a la sesión de caja activa y se registra con el identificador del usuario que realizó la venta

#### Scenario: Ventas y movimientos simultáneos (T-14)
- **WHEN** se registran varias ventas o movimientos de dinero al mismo tiempo sobre la misma caja o cuenta
- **THEN** cada operación bloquea la caja y las cuentas que toca hasta terminar, y los totales de la caja y los saldos de las cuentas reflejan todas las operaciones sin perder ninguna

#### Scenario: Rechazo de venta sin caja abierta
- **WHEN** un usuario intenta registrar una venta y no existe ninguna sesión de caja en estado `ABIERTA`
- **THEN** el sistema deniega el registro de la venta indicando que es obligatorio abrir una caja previamente

#### Scenario: Venta con pago mixto impactando saldos de efectivo y QR
- **WHEN** se registra una venta de 100.00 Bs con método `MIXTO` desglosado en 40.00 Bs efectivo y 60.00 Bs QR
- **THEN** la sesión de caja activa incrementa sus ventas en efectivo por 40.00 Bs, sus ventas en QR por 60.00 Bs, y su efectivo esperado en 40.00 Bs

#### Scenario: Transacción de anulación revirtiendo saldos de la caja activa
- **WHEN** se anula una venta perteneciente a la caja abierta que contenía 40.00 Bs en efectivo y 60.00 Bs en QR
- **THEN** la sesión de caja registra una transacción de tipo `ANULACIÓN`, deduce 40.00 Bs del saldo de ventas en efectivo, 60.00 Bs de las ventas en QR, y actualiza el efectivo esperado consecuentemente

### Requirement: Pantalla unificada POS y gestión de caja
El sistema SHALL consolidar el terminal de punto de venta (POS) y la gestión operativa de caja en una única pantalla denominada "POS" (`/pos`), adaptando su contenido al estado de la caja compartida y sin pantallas independientes para la caja actual.

#### Scenario: Visualización de POS con caja cerrada
- **WHEN** el usuario accede a la pantalla "POS" y la caja compartida está cerrada
- **THEN** el sistema muestra el estado de caja cerrada, presenta el botón para abrir nueva caja (solicitando monto inicial obligatorio y comentario opcional), y bloquea/no permite el registro de ventas

#### Scenario: Visualización de POS con caja abierta
- **WHEN** el usuario accede a la pantalla "POS" y la caja compartida está abierta
- **THEN** el sistema muestra el resumen financiero de la caja actual con sus indicadores (monto inicial, ventas efectivo, ventas QR, gastos de caja y efectivo esperado en gaveta calculado por el servidor según CAJ-03), selector de vistas para alternar entre ventas y compras/gastos de la sesión, los datos de apertura y la opción de cerrar la caja

#### Scenario: Registro de ventas dentro del POS
- **WHEN** un usuario registra una venta desde la pantalla POS abierta con método `EFECTIVO` o `QR`
- **THEN** la venta se asocia automáticamente a la sesión de caja activa, se agrega a la lista de transacciones del turno y actualiza los indicadores financieros en tiempo real

#### Scenario: Restricción estricta de navegación hacia el historial
- **WHEN** el usuario se encuentra en la pantalla POS (sea con caja abierta o cerrada)
- **THEN** la pantalla no muestra ningún botón, enlace ni acceso directo hacia la pantalla de historial de cajas

### Requirement: Cierre de caja con monto obligatorio y comentario opcional
El sistema SHALL permitir el cierre de la sesión de caja activa requiriendo obligatoriamente el monto de cierre y permitiendo opcionalmente un comentario de cierre.

#### Scenario: Cierre exitoso de sesión
- **WHEN** el usuario proporciona un monto de cierre y confirma la acción
- **THEN** el sistema actualiza el estado de la sesión a `CERRADA`, guarda la fecha y hora de cierre, el usuario que ejecutó el cierre, el monto de cierre, y bloquea el registro de nuevas ventas sobre dicha sesión

#### Scenario: Sin monto contado no se cierra (CAJ-04)
- **WHEN** se abre el modal de cierre y no se contó nada: ni cortes, ni reservas, ni un monto directo
- **THEN** el monto contado está vacío («Sin contar», «Falta el monto contado»), no se muestra faltante y «Confirmar y cerrar caja» está desactivado. En el arqueo hay monto en cuanto se escribe un billete, una moneda o una reserva, y al borrar todo vuelve a quedar vacío. En el conteo directo un 0 escrito a mano sí es un monto. El borrador (CAJ-15) guarda el monto vacío como vacío. Pruebas en `close-cash-modal.component.spec.ts`.

#### Scenario: Inmutabilidad de caja cerrada
- **WHEN** una caja pasa a estado `CERRADA`
- **THEN** el sistema no permite asociarle nuevas transacciones ni reabrirla, con una sola excepción: la última caja cerrada se puede reabrir con motivo mientras no se haya abierto otra después (CAJ-14)

### Requirement: Conteo opcional mediante cortes de denominaciones
El sistema SHALL permitir calcular el monto de cierre a través de una matriz de cortes de billetes y monedas bolivianas (Bs 200, 100, 50, 20, 10, 5, 2, 1, 0.50, 0.20, 0.10), desglosando cantidades en "Caja" y "Reserva".

#### Scenario: Cálculo automático por denominación
- **WHEN** el usuario registra en la denominación Bs 10 una cantidad de 10 en "Caja" y 40 en "Reserva"
- **THEN** el sistema calcula automáticamente `(10 + 40) × 10 = 500.00 Bs` para esa denominación y suma su contribución al total de cortes

#### Scenario: Traslado de total de cortes al monto de cierre
- **WHEN** el usuario utiliza la herramienta de cortes y selecciona aplicar el total
- **THEN** el monto calculado se asigna automáticamente al campo de monto de cierre y los cortes registrados se guardan para su posterior auditoría

#### Scenario: Ingreso directo de monto de cierre sin cortes
- **WHEN** el usuario ingresa manualmente el monto de cierre sin llenar la tabla de cortes
- **THEN** el sistema acepta el monto de cierre directo sin exigir el desglose de denominaciones

#### Scenario: Cortes que no suman el monto contado (segunda revisión, 29-10-2026)
- **WHEN** se cierra con cortes (por ejemplo un billete de Bs 100) y un monto contado distinto de su suma (Bs 3.500,00)
- **THEN** el servidor rechaza el cierre con «Los cortes suman Bs 100,00 y el monto contado es Bs 3.500,00; corrija el conteo o deje los cortes vacíos.» y la caja sigue abierta. Un corte que no es billete ni moneda boliviana o uno repetido también se rechaza; las filas en 0 no se guardan. En la pantalla, «Conteo Global Directo» ya no envía los cortes cargados antes: solo el arqueo detallado los envía, con su total como monto. La diferencia del modal se redondea al centavo y el faltante se muestra sin doble signo («Faltante: Bs 50,00»). Pruebas en `CashSessionServiceTest` y `close-cash-modal.component.spec.ts`.

#### Scenario: Reservas sueltas de billetes y monedas (CAJ-04)
- **WHEN** en el arqueo detallado se cuentan Bs 1.000 en cortes y se escriben «Reserva billetes» 150 y «Reserva monedas» 200
- **THEN** cada columna suma su reserva a su subtotal, el total contado es Bs 1.350 y la diferencia se calcula con ese total; el cierre guarda las dos reservas (`closing_reserve_bills` y `closing_reserve_coins` de la caja) y el servidor exige que cortes + reservas sumen el monto contado, si no responde «Los cortes y las reservas suman Bs 1.350,00 y el monto contado es Bs 1.300,00; corrija el conteo o deje los cortes y las reservas vacíos.» y la caja sigue abierta. Solo con reservas también vale. Una reserva negativa se rechaza («La reserva de billetes no puede ser negativa.») y en la pantalla no deja cerrar; una reserva en 0 no se guarda. El conteo directo no envía cortes ni reservas

#### Scenario: Consulta de la caja actual sin caja abierta
- **WHEN** el POS o la barra de navegación piden `GET /api/cash-sessions/current` y no hay caja abierta
- **THEN** el servidor responde 204 sin cuerpo (no un 404) y la pantalla la toma como caja cerrada, sin errores en la consola. Pruebas en `CashSessionControllerTest` y `cash.service.spec.ts`.

### Requirement: Cálculo y visualización de diferencia de caja
El sistema SHALL calcular y mostrar automáticamente la diferencia entre el monto de cierre y el monto esperado en efectivo antes de confirmar el cierre de la caja.

#### Scenario: Presentación de balance con diferencia
- **WHEN** el usuario se encuentra en el diálogo de confirmación de cierre
- **THEN** el sistema muestra el monto esperado en efectivo, el monto de cierre y la diferencia calculada (`monto de cierre - monto esperado en efectivo`), permitiendo cerrar la caja aún si existe diferencia (positiva o negativa)

#### Scenario: Revisar diferencia (CAJ-05)
- **WHEN** la diferencia entre lo contado y lo esperado supera Bs 20 (`DIFFERENCE_REVIEW_THRESHOLD`) y se pulsa cerrar
- **THEN** el modal pasa al paso «Revisar diferencia» (`close-cash-review`): esperado, contado, sobrante o faltante y el ajuste que se registrará («Faltante al cierre de caja #N» por el monto, en la cuenta Caja); «Volver al conteo» regresa sin cerrar y «Cerrar con faltante» o «Cerrar con sobrante» cierra. Con Bs 20 o menos cierra directo. Al volver a abrir el modal empieza en el conteo. Pruebas en `close-cash-modal.component.spec.ts`.

#### Scenario: Aviso final del cierre (CAJ-05)
- **WHEN** la caja se cierra
- **THEN** con cuadre exacto el aviso es verde («Caja #N cerrada con cuadre exacto.»); con diferencia es ámbar («Caja #N cerrada con faltante de Bs 4,32, registrado como ajuste en la cuenta Caja.»). Pruebas en `pos.component.spec.ts` y `pos-feedback-banner.component.spec.ts`.

### Requirement: Efectivo esperado único (CAJ-03, T-15)
El sistema SHALL calcular el efectivo esperado en un solo lugar del servidor como monto inicial + ventas en efectivo + transferencias hacia Caja − gastos de Caja − transferencias desde Caja, contando solo movimientos activos vinculados a la caja. Las pantallas muestran ese valor y no lo recalculan.

#### Scenario: Transferencias en ambos sentidos
- **WHEN** la caja abrió con 200.00 Bs, vendió 850.00 Bs en efectivo, gastó 120.00 Bs, retiró 300.00 Bs a «Efectivo» y recibió 50.00 Bs de cambio desde «Efectivo»
- **THEN** el efectivo esperado es 680.00 Bs

#### Scenario: Anulación de un movimiento de Caja
- **WHEN** se anula un gasto o una transferencia de Caja de la caja abierta
- **THEN** el efectivo esperado deja de contarlo

#### Scenario: Devolución de cliente (INV-13)
- **WHEN** se registra en el POS una devolución de Bs 30.00 con la caja abierta
- **THEN** sale de Caja como gasto «Devolución» de esa caja y el efectivo esperado baja Bs 30.00; al anularla, vuelve.
  Se lista y se anula en la pestaña «Devoluciones», no en la de gastos (`inventory.md`)

### Requirement: Movimientos de Caja con caja abierta (T-16)
El sistema SHALL exigir una caja abierta para todo gasto o transferencia que salga o entre a la cuenta Caja y vincularlo a esa caja en el servidor, ignorando la caja que envíe el cliente.

#### Scenario: Movimiento de Caja sin caja abierta
- **WHEN** no hay caja abierta y se registra un gasto en Caja o una transferencia desde o hacia Caja
- **THEN** el sistema lo rechaza con «Los movimientos de la cuenta Caja requieren una caja abierta.» sin tocar saldos

#### Scenario: Movimiento de una caja cerrada
- **WHEN** se intenta editar o anular un movimiento vinculado a una caja cerrada
- **THEN** el sistema lo rechaza (CAJ-06); la corrección se registra en la caja actual

### Requirement: Ingresos y retiros de caja desde el POS (CAJ-08)
El sistema SHALL registrar desde la pantalla POS los ingresos y retiros de efectivo de la gaveta («salida interna») como una transferencia entre la cuenta Caja y otra cuenta activa, con monto y comentario obligatorio, vinculada a la caja abierta.

#### Scenario: Retiro de caja
- **WHEN** con la caja abierta el usuario registra un retiro de 300.00 Bs a la cuenta «Efectivo» con el comentario «Depósito al banco»
- **THEN** se crea una transferencia de Caja a «Efectivo» con descripción «Retiro de caja a Efectivo» y el comentario en notas; el saldo de Caja baja 300.00 Bs, el de «Efectivo» sube 300.00 Bs y el efectivo esperado baja 300.00 Bs

#### Scenario: Ingreso a caja
- **WHEN** con la caja abierta el usuario registra un ingreso de 50.00 Bs desde «Efectivo» con el comentario «Cambio»
- **THEN** se crea una transferencia de «Efectivo» a Caja y el efectivo esperado sube 50.00 Bs

#### Scenario: Datos inválidos
- **WHEN** falta el comentario, el monto no es mayor a 0, la otra cuenta es Caja o el retiro supera el saldo de la cuenta Caja
- **THEN** el sistema lo rechaza sin tocar saldos

#### Scenario: Sin caja abierta
- **WHEN** no hay caja abierta y se intenta un ingreso o retiro
- **THEN** se rechaza con «Los movimientos de la cuenta Caja requieren una caja abierta.»

#### Scenario: Anulación desde el POS
- **WHEN** el usuario anula con motivo un ingreso o retiro de la caja abierta desde la pestaña «Ingresos / Retiros»
- **THEN** se revierten ambos saldos, el efectivo esperado deja de contarlo y el movimiento queda anulado; por esta vía el POS no anula gastos ni movimientos de una caja cerrada

### Requirement: Ajuste automático por sobrante o faltante al cerrar (CAJ-09)
El sistema SHALL registrar al cerrar la caja la diferencia (monto de cierre − efectivo esperado) como un movimiento de la cuenta Caja con la categoría de sistema «Ajuste», en la misma transacción del cierre, para que el saldo de Caja coincida con lo contado.

#### Scenario: Cierre con sobrante
- **WHEN** el efectivo esperado es 100.00 Bs y se cierra con 112.50 Bs
- **THEN** se crea un ingreso de 12.50 Bs en Caja con la categoría Ajuste (ingreso), descripción «Sobrante al cierre de caja #N», el comentario de cierre en notas y vinculado a la caja cerrada; el saldo de Caja sube 12.50 Bs

#### Scenario: Cierre con faltante
- **WHEN** el efectivo esperado es 100.00 Bs y se cierra con 93.00 Bs
- **THEN** se crea un gasto de 7.00 Bs en Caja con la categoría Ajuste (gasto) y descripción «Faltante al cierre de caja #N»; el saldo de Caja baja 7.00 Bs

#### Scenario: Cuadre exacto
- **WHEN** el monto de cierre es igual al efectivo esperado
- **THEN** no se crea ningún ajuste

#### Scenario: Ajuste inmutable
- **WHEN** se intenta editar o anular el ajuste desde Finanzas o desde el POS
- **THEN** se rechaza (CAJ-06, «Los ajustes de caja se generan al abrir o cerrar la caja y no se pueden editar ni anular.»); el ajuste de cierre solo se anula al reabrir su caja (CAJ-14), y el de apertura nunca

### Requirement: Historial y consulta detallada en pantalla "Cajas"
El sistema SHALL listar el historial cronológico de sesiones de caja y permitir consultar el detalle integral de cada sesión seleccionada.

#### Scenario: Listado de historial de cajas
- **WHEN** el usuario navega a la sección "Cajas"
- **THEN** el sistema presenta la tabla de sesiones mostrando identificador, fechas/horas de apertura y cierre, usuarios de apertura y cierre, monto inicial, monto de cierre, diferencia y estado
- **NOTA** La cantidad de ventas de una caja no cuenta las anuladas (095), igual que sus totales: en la caja abierta,
  el cierre, la reapertura, el historial, el detalle (que sí lista las anuladas) y el tablero
  (`countByCashSessionIdAndStatus`, `countSalesBySession`). Prueba en `CashReopenIntegrationTest`.
- **NOTA** Las ventas de todas las cajas se cuentan en una sola consulta (`GROUP BY`), y el detalle de una caja carga
  las líneas de sus ventas en lotes de 50 (`default_batch_fetch_size`), no una consulta por caja ni por venta. Pruebas en
  `QueryCountIntegrationTest`: el número de consultas es el mismo con 1 o con 9 cajas o ventas.

#### Scenario: Consulta de detalle de una sesión cerrada
- **WHEN** el usuario selecciona una caja del historial
- **THEN** el sistema muestra información de apertura (usuario, fecha, monto inicial, comentario si existe), ventas asociadas por método de pago (`EFECTIVO` y `QR`), información de cierre (usuario, fecha, monto de cierre, comentario si existe, diferencia) y el desglose de cortes de denominación si fueron utilizados, con «Reserva billetes» y «Reserva monedas» si las hubo (CAJ-04); una reapertura muestra las reservas del cierre que deshizo (CAJ-14)

### Requirement: Conteo guardado en el equipo (CAJ-15)
Lo escrito en el modal de cierre queda en el navegador de ese equipo hasta que la caja se cierra.

#### Scenario: Cerrar el modal o recargar
- **WHEN** se escriben cortes, reservas o el comentario y se cancela, se cierra el modal o se recarga la página
- **THEN** al abrir de nuevo el cierre de esa caja aparece lo escrito, con el mismo modo (arqueo o directo) y el monto directo si lo había

#### Scenario: Cerrar la caja
- **WHEN** la caja se cierra con éxito
- **THEN** lo guardado se borra y la caja siguiente empieza en 0; si el servidor rechaza el cierre, lo escrito se conserva

#### Scenario: Otra caja u otro equipo
- **WHEN** lo guardado es de otra caja (por ejemplo, cerrada desde otro equipo)
- **THEN** se descarta y el modal empieza vacío; lo escrito en un equipo no aparece en otro

### Requirement: Día de operación de la caja (CAJ-11)
El sistema SHALL dar a cada caja un día de operación, el elegido al abrirla (CAJ-12; hoy en la tienda, America/La_Paz, por defecto), y SHALL contar para ese día sus ventas y todos los movimientos vinculados a ella o a sus ventas (gastos, pagos de pedidos, ingresos y retiros, ajustes de apertura y cierre, devoluciones y cobros desde Caja, e ingresos en efectivo y QR de sus ventas), aunque se registren pasada la medianoche o la caja se cierre al día siguiente. La fecha y hora reales de carga se guardan y se siguen viendo.

#### Scenario: Apertura
- **WHEN** se abre una caja a las 09:10 del 31/10 (hora de La Paz) con el día propuesto
- **THEN** su día de operación es 31/10

#### Scenario: Venta pasada la medianoche
- **WHEN** en esa caja se registra una venta a las 00:20 del 1/11
- **THEN** la venta cuenta para el 31/10 en el historial de ventas, en ventas por día, en ventas por proveedor, en los totales y en el dashboard; su detalle muestra «Día 31/10 · cargada el 01/11 00:20»

#### Scenario: Movimientos pasada la medianoche
- **WHEN** en esa caja se registra a las 00:30 del 1/11 un gasto, un pago de pedido, un ingreso o retiro, una devolución o un cobro desde Caja
- **THEN** el movimiento cuenta para el 31/10 en Finanzas, en movimientos por categoría y mes, en gastos por categoría del dashboard y en Compras y Deudas; su fecha y hora de carga siguen siendo 01/11 00:30

#### Scenario: Cierre al día siguiente
- **WHEN** esa caja se cierra a las 08:00 del 1/11
- **THEN** el ajuste por sobrante o faltante (CAJ-09) cuenta para el 31/10 y el cierre guarda la fecha y hora real 01/11 08:00

#### Scenario: Ingreso QR de una venta
- **WHEN** una venta QR de esa caja genera su ingreso en la cuenta QR (sin caja)
- **THEN** ese ingreso también cuenta para el 31/10, porque va con su venta

#### Scenario: Ventas de Mami y al costo en Deudas
- **WHEN** una venta de esa caja es de un producto de Mami (POS-13) o es al costo a crédito (DEU-05)
- **THEN** en Deudas se ve en el 31/10; los saldos no cambian

#### Scenario: Movimiento que no es de Caja
- **WHEN** se registra un movimiento que no es de Caja ni de una venta (por ejemplo, un gasto desde Bisa en Finanzas, o un cobro por QR)
- **THEN** su día es el de su registro, como antes

#### Scenario: Caja inicial propuesta
- **WHEN** se pide la caja inicial propuesta (CAJ-10)
- **THEN** sigue siendo el monto de la última caja cerrada según su fecha y hora real de cierre; el efectivo esperado (CAJ-03) tampoco cambia

#### Scenario: Historial y detalle de cajas
- **WHEN** el historial de cajas muestra una caja
- **THEN** se ve su día de operación (columna Día) y, si es distinto del día de apertura, «Día 28/10 · abierta el 29/10»; el detalle muestra lo mismo en «Datos de apertura» y en la pestaña Ventas marca las ventas cargadas otro día

#### Scenario: Marcas y filtros
- **WHEN** una venta o un movimiento tiene un día de operación distinto al de su carga
- **THEN** el historial de ventas, el detalle de la venta, la lista de movimientos de Finanzas y los historiales de Compras y Deudas muestran «Día dd/mm · cargada el dd/mm hh:mm»; los reportes no llevan marca, y filtrar por fechas el historial de ventas o la lista de Finanzas filtra por día de operación

#### Scenario: Al desplegar
- **WHEN** se aplica el cambio
- **THEN** cada caja ya registrada toma como día el de su apertura y cada venta, movimiento, pago de pedido, devolución y cobro el día en que se registró (La Paz), así que fuera de la corrección de las #146 a #148 ningún reporte cambia; las cajas, ventas y movimientos históricos (FIN-11) mantienen el día de la planilla

### Requirement: Elegir el día al abrir la caja (CAJ-12)
El sistema SHALL pedir el día de operación al abrir una caja: hoy por defecto, o un día anterior con comentario. Nunca un día futuro, ni uno igual o anterior al de la última caja, también si es histórica. No hay límite de días atrás y el día no cambia después de abrir.

#### Scenario: Formulario de apertura
- **WHEN** se abre el formulario de apertura
- **THEN** el día propuesto es hoy (hora de La Paz) y se pueden elegir solo días posteriores al de la última caja y hasta hoy

#### Scenario: Apertura con el día de hoy
- **WHEN** se abre con el día de hoy
- **THEN** no hace falta comentario por el día, y todo funciona como antes

#### Scenario: Día anterior sin comentario
- **WHEN** se elige un día anterior a hoy sin comentario
- **THEN** se rechaza con «Elegir un día anterior pide un comentario.»

#### Scenario: Un solo comentario
- **WHEN** la apertura pide comentario por el día y también por cambiar el monto (CAJ-10)
- **THEN** basta un solo comentario

#### Scenario: Día futuro
- **WHEN** se pide un día futuro, aunque sea llamando directo a la API
- **THEN** se rechaza con «El día de la caja no puede ser futuro.»

#### Scenario: Día igual o anterior al de la última caja
- **WHEN** se pide un día igual o anterior al de la última caja, también si es histórica
- **THEN** se rechaza con «El día debe ser posterior al de la última caja (#148, 30/10).»

#### Scenario: La caja de hoy ya está cerrada
- **WHEN** la última caja ya es de hoy y está cerrada
- **THEN** no se puede abrir otra hoy, y la pantalla lo explica con «La caja de hoy (#N) ya se cerró. Si fue por error, puedes reabrirla desde el Historial de cajas.», sin enlace, porque el POS no lleva accesos al historial

#### Scenario: Aperturas simultáneas
- **WHEN** dos personas abren caja al mismo tiempo, con el mismo día o con días distintos
- **THEN** solo una lo logra. La base no permite dos cajas abiertas ni dos cajas con el mismo día

#### Scenario: El día no cambia
- **WHEN** una caja está abierta o cerrada
- **THEN** no hay forma de cambiar su día, ni en la pantalla, ni en la API, ni en la entidad

#### Scenario: Caja de un día anterior
- **WHEN** una caja se abre con un día anterior
- **THEN** su apertura guarda la fecha y hora reales y quién la abrió, y todo lo suyo cuenta para ese día (CAJ-11)

#### Scenario: Marca de la caja abierta
- **WHEN** la caja abierta no es de hoy, sea porque se abrió con un día anterior o porque sigue abierta o se reabrió en un día posterior al suyo
- **THEN** el POS, «Registrar venta» y «Caja actual» del dashboard muestran «Día 28/10 · abierta el 30/10», también si se abrió ese mismo día («Día 02/11 · abierta el 02/11»). Si es de hoy, no se muestra marca

#### Scenario: Cierre de una caja de un día pasado
- **WHEN** se cierra una caja de un día pasado
- **THEN** se cuenta la gaveta como en cualquier cierre, y el ajuste (CAJ-09) y la caja inicial propuesta para la siguiente (CAJ-10) funcionan igual

#### Scenario: Al desplegar
- **WHEN** se aplica el cambio en una base sin días repetidos
- **THEN** el índice de un día por caja es completo. En una base con días repetidos (desarrollo) deja fuera las cajas hasta el último número repetido y avisa con un `WARNING`, sin mover ningún dato

### Requirement: Secuencia de cajas y días sin atención (CAJ-13)
El sistema SHALL mantener las cajas en secuencia: no se abre el día D si queda atrás un día que no es domingo sin caja y sin la marca «sin atención». Quien abre la caja confirma esa marca con un comentario propio.

Ejemplo: la última caja es del viernes 30/10 y hoy es martes 3/11. Faltan el sábado 31/10 y el lunes 2/11; el domingo 1/11 no cuenta.

#### Scenario: Siguiente día
- **WHEN** se elige el 31/10
- **THEN** la caja se abre sin preguntar nada sobre otros días, porque no queda ningún día atrás sin resolver

#### Scenario: Días que faltan
- **WHEN** se elige el 3/11
- **THEN** la pantalla lista «sábado 31/10» y «lunes 2/11» y pregunta «¿No hubo atención esos días?». Para seguir hay que confirmar y escribir un comentario

#### Scenario: Confirmación
- **WHEN** se confirma
- **THEN** esos días quedan marcados «sin atención», con el comentario, quién y cuándo, y la caja se abre. La marca y la apertura se guardan juntas: si la apertura falla, no queda ninguna marca

#### Scenario: Sin confirmar
- **WHEN** no se confirma
- **THEN** no se abre la caja ni se marca nada, y se puede elegir otro día. Una confirmación no vale para otros días: si cambia el día elegido, hay que volver a confirmar

#### Scenario: API sin confirmar
- **WHEN** se llama a la API para abrir el 3/11 sin confirmar, o confirmando otros días
- **THEN** se rechaza con «Falta resolver: 31/10, 2/11.»; confirmar días que ya no faltan se rechaza con «Esos días ya no faltan; vuelve a abrir el formulario.»

#### Scenario: Confirmar sin comentario
- **WHEN** se confirman los días sin comentario
- **THEN** se rechaza con «Confirmar los días sin atención pide un comentario.» Es un campo aparte del comentario de apertura: con un día anterior, un monto cambiado y días que faltan se piden dos comentarios

#### Scenario: Domingos
- **WHEN** el día que falta es domingo
- **THEN** no se pregunta por él ni se marca. Un domingo elegido se abre como cualquier otra caja, y el día que no sea domingo que falte antes se resuelve igual; si un domingo tuvo caja o no la tuvo, el lunes siguiente se abre igual

#### Scenario: Día marcado
- **WHEN** un día ya está marcado «sin atención»
- **THEN** no se puede abrir una caja de ese día ni quitar la marca

#### Scenario: Bases sin cajas del sistema
- **WHEN** no hay ninguna caja que no sea histórica (bases de desarrollo)
- **THEN** la regla no pide días atrás

#### Scenario: Al desplegar
- **WHEN** se despliega
- **THEN** no se marca nada solo. La regla mira desde la última caja hacia adelante; hoy, desde la #148 (30/10)

### Requirement: Reabrir la última caja (CAJ-14)
El sistema SHALL permitir reabrir con motivo la última caja cerrada, mientras no se haya abierto otra después, anulando el ajuste de su cierre y guardando lo que el cierre tenía. Es la única excepción a la inmutabilidad de una caja cerrada (CAJ-06).

#### Scenario: Quién tiene la acción
- **WHEN** se ve el historial de cajas y no hay caja abierta
- **THEN** la caja cerrada más reciente que no es histórica tiene la acción «Reabrir». Ninguna otra la tiene

#### Scenario: Sin motivo
- **WHEN** se reabre sin motivo
- **THEN** se rechaza con «El motivo es obligatorio.»

#### Scenario: Reapertura
- **WHEN** se reabre con motivo
- **THEN** la caja vuelve a `ABIERTA` con su mismo número, día, monto inicial, ventas y movimientos, y se vuelve a ver en el POS. Puede hacerlo quien tenga acceso al Historial de cajas; no hay permiso nuevo

#### Scenario: Cierre con sobrante o faltante
- **WHEN** el cierre había registrado un sobrante o faltante (CAJ-09)
- **THEN** ese ajuste queda anulado y el saldo de Caja vuelve a lo que era antes del cierre, aunque sea negativo. El ajuste de apertura (CAJ-10) no se toca. Un faltante anulado queda visible, tachado, en la pestaña de gastos del POS

#### Scenario: Cierre sin diferencia
- **WHEN** el cierre no tuvo diferencia
- **THEN** ningún saldo cambia

#### Scenario: Ajuste que no calza
- **WHEN** el ajuste de cierre no calza con la diferencia de la caja (no existe, hay más de uno, o su monto o tipo no coinciden)
- **THEN** se rechaza con «El ajuste del cierre de la caja #N no coincide con su diferencia; no se puede reabrir.», sin cambiar nada

#### Scenario: Registro
- **WHEN** se reabre
- **THEN** queda registrado quién, cuándo y el motivo, junto con lo que tenía el cierre: monto, cortes, efectivo esperado, diferencia, comentario, fecha y hora, y quién cerró. El detalle de la caja lo muestra, también si se reabrió varias veces

#### Scenario: Caja reabierta
- **WHEN** la caja está reabierta
- **THEN** funciona como cualquier caja abierta: se registran ventas y movimientos, que cuentan para su día, y se pueden anular los suyos según las reglas de siempre

#### Scenario: Volver a cerrar
- **WHEN** se vuelve a cerrar
- **THEN** se cuenta la gaveta de nuevo, se calculan el efectivo esperado y la diferencia con todo lo que tenga la caja, y se registra un ajuste nuevo si hay diferencia. La fecha y hora de cierre son las nuevas, y solo se ven los cortes nuevos

#### Scenario: La caja siguiente
- **WHEN** después se abre la caja siguiente
- **THEN** la caja inicial propuesta es el cierre nuevo

#### Scenario: Caja posterior
- **WHEN** ya se abrió una caja posterior, aunque esté cerrada
- **THEN** se rechaza reabrir con «Solo se puede reabrir la última caja.»

#### Scenario: Caja abierta o histórica
- **WHEN** hay una caja abierta o la caja es histórica
- **THEN** se rechaza, también llamando directo a la API, con «Ya hay una caja abierta; ciérrala antes de reabrir otra.» o «Una caja histórica no se reabre.»

#### Scenario: Reaperturas simultáneas
- **WHEN** dos personas reabren a la vez, o una reabre mientras otra abre una caja nueva
- **THEN** solo una lo logra y nunca quedan dos cajas abiertas

#### Scenario: Reportes
- **WHEN** se pide un reporte de un día con una caja reabierta
- **THEN** no cuenta el ajuste anulado, y sí todo lo demás de la caja

### Requirement: Corrección única de las cajas #146, #147 y #148 (CAJ-11)
Las ventas del 28, 29 y 30/10/2026 se cargaron en cajas abiertas otros días (la #148 se abre el 31/10 para cargar el 30/10). Por decisión de Joaquín del 31/10/2026, una migración que corre una sola vez pasa la #146 al 28/10, la #147 al 29/10 y la #148 al 30/10. No existe pantalla, botón ni permiso para cambiar el día de una caja.

#### Scenario: Despliegue en producción
- **WHEN** se despliega con la #146, la #147 y la #148 ya cerradas
- **THEN** cada una pasa a su día con todas sus ventas (también las anuladas), todos sus movimientos (también los anulados, los ajustes de apertura y cierre y los ingresos QR de sus ventas) y los pagos de pedidos, devoluciones y cobros de esos movimientos, que en Compras y Deudas se ven en el nuevo día

#### Scenario: Nada más cambia
- **WHEN** corre la corrección
- **THEN** no cambian montos, efectivo esperado, monto de cierre, diferencia, cortes, número de caja, usuarios, fechas y horas reales ni saldos

#### Scenario: Bases de desarrollo y pruebas
- **WHEN** alguna de esas cajas no existe, es histórica, sigue abierta o no se abrió (La Paz) entre el 28/10 y el 2/11/2026
- **THEN** esa caja no cambia

#### Scenario: Reportes después del despliegue
- **WHEN** se ven ventas por día del 28, 29 y 30/10
- **THEN** el 28/10 suma las ventas de la #146, el 29/10 las de la #147 y el 30/10 las de la #148; lo mismo en ventas por proveedor, totales, movimientos por categoría y mes, dashboard e historial de ventas filtrado por día

### Requirement: Navegación y estado de caja en el menú principal
El sistema SHALL mantener la opción principal "POS" con una etiqueta reactiva de estado (`Abierta` o `Cerrada`) correspondiente al estado real de la sesión compartida, e integrar la opción "Historial de cajas" dentro del menú desplegable "Ventas".

#### Scenario: Visualización de estado en opción POS
- **WHEN** un usuario autenticado visualiza la opción POS en la navegación
- **THEN** el sistema muestra una etiqueta de estado ("Abierta" en verde cuando hay sesión activa o "Cerrada" en gris/rojo cuando no hay sesión abierta)

#### Scenario: Acceso al historial desde el menú Ventas
- **WHEN** el usuario despliega el menú "Ventas" en la barra de navegación
- **THEN** se muestra la opción "Historial de cajas" permitiendo acceder a la pantalla de consulta y auditoría de sesiones históricas


## Notas de implementación

Detalle de cómo se construyó cada requerimiento, movido desde `requirements.md` el 29-10-2026 sin cambios.

- **CAJ-04 (reservas) y CAJ-15** Trabajo 065 de Foundry. `V33__cash_closing_reserves.sql`: `closing_reserve_bills` y `closing_reserve_coins` (opcionales, ≥ 0) en `cash_sessions` y `cash_session_reopenings`; las cajas anteriores quedan sin reservas. Va después de V31 y V32 (deudas). `CloseCashRequest` recibe `reserveBills` y `reserveCoins`; `buildCuts` valida cortes + reservas contra el monto contado; una reserva en 0 se guarda como nula. Reabrir copia las reservas a la reapertura y las limpia de la caja. El detalle y cada reapertura traen `closingReserveBills` y `closingReserveCoins`. Frontend: filas «Reserva billetes (Bs)» y «Reserva monedas (Bs)» al pie de cada columna del arqueo (controles del formulario, para no pisar lo que se escribe); el borrador lo guarda `CloseCashDraftService` (`core/cash`) en `localStorage` (`akhana.closeCashDraft`, con el id de la caja) en cada cambio, y `CashService.closeSession` lo borra solo al cerrar con éxito. El POS pasa el id de la caja al modal. Pruebas: `CashSessionServiceTest`, `CashSessionControllerTest`, `CashReopenIntegrationTest`, y en el frontend `close-cash-modal`, `cash.service.spec.ts` y `cash-detail-modal`. Migración probada sobre una copia de la base local (152 cajas: sin cambios en sus datos, reservas nulas).

- **CAJ-08** Ingreso y retiro de caja ("salida interna") como transferencia entre Caja y otra cuenta (ej. Efectivo), con comentario. Hecho el 26-10-2026: pestaña «Ingresos / Retiros» del POS (`pages/pos/components/cash-transfers`), permiso `POS`. `POST /api/finances/transactions/cash-transfer` recibe sentido (`INGRESO` o `RETIRO`), la otra cuenta, monto y comentario obligatorio; el servidor arma la `TRANSFERENCIA` (descripción «Retiro de caja a X» o «Ingreso a caja desde X», el comentario va en notas), la vincula a la caja abierta y recalcula el efectivo esperado (T-15, T-16). Un retiro mayor al saldo de la cuenta Caja se rechaza. Se anula desde el POS con motivo (`/cash-transfer/{id}/void`) solo si es una transferencia de la caja abierta. `GET /cash-transfer/accounts` lista las cuentas activas distintas de Caja. Cada cuenta de la respuesta de movimientos trae `cashAccount` para distinguir ingreso de retiro.
- **CAJ-09** Al cerrar, la diferencia se registra automáticamente como ajuste (sobrante o faltante) en la cuenta Caja, para que su saldo coincida con lo contado. Hecho el 26-10-2026 (migración `V13__cash_close_adjustment.sql`): categorías de sistema «Ajuste» de ingreso (`CASH_SURPLUS`) y de gasto (`CASH_SHORTAGE`), reutilizando las que ya se llamen así. En la misma transacción del cierre, si la diferencia (contado − esperado) no es 0, se crea un `INGRESO_MANUAL` (sobrante) o `GASTO_MANUAL` (faltante) en Caja por el valor absoluto, con descripción «Sobrante/Faltante al cierre de caja #N», el comentario de cierre en notas y vinculado a la caja cerrada, así que no se edita ni anula (CAJ-06); el saldo de Caja sube o baja ese monto. Bloqueo caja → cuenta (T-14). Con cuadre exacto no se crea nada. El efectivo esperado guardado de la caja cerrada no cambia. El saldo de Caja coincide con lo contado siempre que al abrir coincidiera con el monto inicial (desde el 29-10-2026 lo asegura el ajuste de apertura de CAJ-10). El modal de cierre avisa que la diferencia se registrará como ajuste. Pruebas en `CashSessionServiceTest`.
- **CAJ-10** La apertura propone como monto inicial el cierre anterior; si se cambia, pide comentario. Hecho el 26-10-2026: `GET /api/cash-sessions/opening-proposal` (permiso POS) devuelve el monto de cierre y el número de la última caja cerrada (por fecha de cierre), o el saldo de la cuenta Caja sin número si no hay ninguna (FIN-01). Al abrir, si existe caja anterior y el monto inicial difiere de su cierre, el comentario de apertura es obligatorio (no vale solo espacios); el servidor lo rechaza con «El monto inicial es distinto al cierre de la caja anterior (Bs X). Indique el motivo en el comentario de apertura.». La primera caja del sistema no exige comentario. El modal de apertura carga la propuesta, la muestra como valor inicial con el número de la caja anterior y marca el comentario como obligatorio en cuanto el monto cambia. Pruebas en `CashSessionServiceTest`, `CashSessionControllerTest` y `cash.service.spec.ts`. Ajuste de apertura, hecho el 29-10-2026 (revisión de flujos antes de producción): cambiar el monto propuesto dejaba el saldo de Caja distinto de lo que había en la gaveta para siempre (cerrar contando 500, abrir con 450 y cuadrar el cierre siguiente dejaba Caja 50 por encima). Ahora la primera caja también exige comentario si el monto difiere del saldo de Caja («El monto inicial es distinto al saldo de la cuenta Caja (Bs X)…»), y al abrir se compara el monto inicial con el saldo de Caja (bloqueado después de guardar la caja): la diferencia se registra como `INGRESO_MANUAL` o `GASTO_MANUAL` «Ajuste» (`CASH_SURPLUS`/`CASH_SHORTAGE`) en Caja, «Diferencia al abrir la caja #N», con el comentario de apertura en notas y vinculado a la caja nueva. Las sumas del efectivo esperado (`sumActiveCashOutflowsBySessionId`, `sumActiveCashInflowsBySessionId`) excluyen las categorías Ajuste, así el esperado de la caja nueva arranca en el monto inicial; los movimientos Ajuste no se editan ni anulan desde Finanzas ni desde el POS («Los ajustes de caja se generan al abrir o cerrar la caja…»). El modal de apertura muestra la propuesta también en la primera caja y avisa que la diferencia irá a Caja como ajuste. Aviso de efectivo (CAJ-03): `app-cash-limit-warning` (en `shared/components`) avisa sin bloquear cuando una salida de Caja supera el efectivo esperado de la caja abierta; está en el gasto de caja, el retiro, el gasto y la transferencia de Finanzas, el pago de un pedido, el pago inicial y el envío del formulario de pedido (con la suma si ambos salen de Caja, `specs/purchases.md`) y la devolución a una persona. `app-cash-closed-note` avisa cuando se elige Caja y el servidor responde que no hay caja abierta, y el formulario desactiva su botón de guardar; la opción ya no dice «(caja abierta)» en Compras ni en Deudas. El modal de gasto de caja salió de `pos.component.html` a `pages/pos/components/cash-expense-modal` y ya no propone ninguna categoría (antes proponía la primera, «Ajuste»). Pruebas en `CashSessionServiceTest`, `FinancialTransactionServiceTest`, `cash-expense-modal.component.spec.ts` y `cash-limit-warning.component.spec.ts`.
- **T-14** · V1 — Hallazgo: Saldos de cuenta (`current_balance`) y totales de caja se actualizan leyendo y reescribiendo la entidad, sin bloqueo ni `@Version`. Dos ventas o movimientos simultáneos pueden perder una actualización y desalinear el saldo. La apertura de caja verifica "no hay otra abierta" sin bloqueo. Requerimiento: Toda operación de dinero bloquea la cuenta y la caja que toca (`SELECT … FOR UPDATE` o versión optimista con reintento) dentro de su transacción, con prueba concurrente. Hecha el 25-10-2026: bloqueo pesimista (`@Lock(PESSIMISTIC_WRITE)`) en los repositorios. Orden fijo para evitar deadlocks: primero el movimiento (anulación o edición), luego la caja, luego las cuentas ordenadas por id en una sola consulta (`findAllByIdForUpdate`, `findSaleAccountsForUpdate`). Lo aplican ventas, anulación de ventas, cierre de caja, el endpoint heredado de ventas de caja, y alta, edición y anulación de movimientos de finanzas (incluye gastos de caja y transferencias); los movimientos que tocan la cuenta Caja bloquean también la caja abierta. La apertura se apoya en el índice único parcial de caja ABIERTA: si dos aperturas pasan la verificación a la vez, la segunda falla al guardar y responde el mismo «Ya existe una caja abierta». Prueba `MoneyConcurrencyIntegrationTest` contra PostgreSQL: 8 ventas simultáneas (saldo de Caja, totales de caja y números distintos), 8 transferencias cruzadas entre dos cuentas, y 8 aperturas simultáneas (queda una sola); limpia sus datos y se omite si la base ya tiene una caja abierta. Orden unificado el 29-10-2026: movimiento o documento (pedido) → caja → persona o cliente → cuentas por id; desde CAJ-12 abrir y reabrir toman antes el bloqueo de apertura, y nadie más lo toma. Antes las devoluciones a personas y los cobros bloqueaban la persona o el cliente antes que la caja, al revés que las ventas; anular un pedido bloqueaba las personas antes que la caja; y registrar un pedido con envío desde Bisa y primer pago desde Caja bloqueaba Bisa antes que la caja. Ahora `registerPurchase` bloquea primero la caja si alguna cuenta es Caja, luego la persona y luego las dos cuentas juntas; `voidPurchase` bloquea la caja de sus movimientos antes que las personas; devoluciones y cobros bloquean la caja antes que la persona o el cliente, y sus anulaciones leen el movimiento solo para saber su caja y vuelven a leer el registro después de los bloqueos. Pruebas de orden en `CreditorServiceTest` y `PurchaseServiceTest`.
- **T-15** · V1 — Hallazgo: El efectivo esperado se calcula como inicial + ventas en efectivo − gastos manuales de Caja. Las transferencias desde Caja se vinculan a la caja pero la consulta las excluye, y las transferencias hacia Caja ni se vinculan: el saldo de la cuenta Caja y el efectivo esperado divergen. La fórmula está copiada en cinco lugares (caja, ventas, finanzas ×3). Requerimiento: Un único cálculo de efectivo esperado según CAJ-03, que incluye transferencias desde y hacia Caja (CAJ-08) y pagos de pedidos (COM-06), usado por todos los servicios y cubierto con pruebas. Hecha el 25-10-2026: `ExpectedCashCalculator` (inicial + ventas en efectivo + transferencias hacia Caja − gastos de Caja − transferencias desde Caja, solo movimientos activos de la caja) lo usan caja, ventas y finanzas; el POS muestra el valor del servidor y ya no lo recalcula, y su lista de gastos solo muestra `GASTO_MANUAL`. Las transferencias hacia Caja se vinculan a la caja abierta. Se mantiene el orden de bloqueo de T-14. Pruebas: `ExpectedCashCalculatorTest`, sumas contra PostgreSQL en `FinancialTransactionRepositoryTest` (excluye anulados, otras cuentas y otras cajas) y cierre con transferencias en `CashSessionServiceTest`. Desde el 25-10-2026 los pagos de pedidos y los envíos pagados desde Caja entran como gastos de Caja (COM-06).
- **T-16** · V1 — Hallazgo: Un gasto o transferencia desde Caja sin caja abierta se registra igual, sin caja. El cliente puede enviar `cashSessionId` de una caja cerrada o de otra cuenta. Editar o anular un gasto de una caja cerrada recalcula el efectivo esperado de esa caja (rompe CAJ-06). Requerimiento: Los movimientos de la cuenta Caja exigen caja abierta y el servidor los vincula a ella; los movimientos de una caja cerrada no se editan ni anulan, se corrigen en la caja actual. Hecha el 25-10-2026: gasto o transferencia desde o hacia Caja sin caja abierta responde «Los movimientos de la cuenta Caja requieren una caja abierta.»; el `cashSessionId` del cliente se ignora (los movimientos fuera de Caja quedan sin caja). La edición ya no cambia la cuenta (T-05), así que un gasto no entra ni sale de Caja al editarse. Editar o anular un movimiento de una caja cerrada responde «No se pueden editar/anular movimientos de una caja cerrada; corríjalos en la caja actual.». Pruebas en `FinancialTransactionServiceTest`.
- **CAJ-11** Día de operación de la caja. Hecho el 31-10-2026 (trabajo 007 de Foundry, spec versión 2). Migración `V21__cash_operation_day.sql`: columna `operation_date DATE NOT NULL` en `cash_sessions`, `sales`, `financial_transactions`, `purchase_payments`, `creditor_repayments` y `customer_collections`, cargada con `(fecha AT TIME ZONE 'America/La_Paz')::date` de `opened_at`, `created_at`, `transaction_date`, `payment_date`, `repayment_date` y `collection_date` (la misma expresión que usaban los reportes, así que al desplegar nada cambia de día; las históricas están a las 09:00 o 12:00 del día de la planilla), e índices por día en cajas, ventas y movimientos. Cada alta pone el día (sin `@PrePersist`: olvidarlo falla por el `NOT NULL`): la caja, el de su apertura (`StoreFormat.storeDay`); la venta, el de su caja; los ingresos de una venta (efectivo y QR), el de la venta; los movimientos de Caja (gastos, ingresos y retiros, pagos de pedidos y envíos, devoluciones, cobros, ajustes de apertura y cierre), el de la caja abierta bloqueada; el pago de pedido con cuenta, el de su gasto, y el pagado por una persona, el día de su registro; lo que no es de Caja ni de una venta, el día de su registro; las altas de la migración histórica, el día de la planilla. En las entidades el día es `updatable = false` salvo en la caja. Lecturas por día de operación con `LocalDate` inclusivos (`operation_date BETWEEN :from AND :to`): historial de ventas (orden día y hora de carga), ventas por día y por proveedor, movimientos por categoría y mes y transferencias (FIN-10), cobro y top de productos del dashboard, lista de movimientos de Finanzas y de una cuenta (`GET /api/finances/transactions` y `/accounts/{id}/transactions` reciben ahora `from` y `to` como días en vez de `startDate`/`endDate` como instantes), historial de personas y de clientes de Deudas (orden día, hora y alta) y pagos de un pedido. Sin cambio: caja inicial propuesta (último cierre real), efectivo esperado, «últimos movimientos» del resumen de Finanzas, consumos y fecha de los pedidos. Las respuestas de venta, movimiento, pago de pedido, caja (resumen y detalle) y entradas de historial de Deudas traen `operationDate`. Frontend: `operationDayLabel` y `sessionDayLabel` en `shared/utils/store-date.ts`; marca «Día dd/mm · cargada el dd/mm hh:mm» en historial y detalle de ventas, Finanzas, pagos de un pedido y detalle de persona y cliente; columna Día y «Día dd/mm · abierta el dd/mm» en historial y detalle de cajas. Desde CAJ-12 el día de la caja es el elegido al abrir y también es `updatable = false` en la entidad. Corrección única en `V22__cash_sessions_146_148_day_fix.sql` (#146 → 28/10, #147 → 29/10, #148 → 30/10, solo si existe, no es histórica, está `CERRADA` y se abrió en La Paz entre el 28/10 y el 2/11/2026), con el motivo en el SQL: mueve las ventas de la caja por `cash_session_id`, sus movimientos por `cash_session_id` y los de sus ventas por `sale_id`, y los pagos, devoluciones y cobros de esos movimientos; solo cambia `operation_date`. Pruebas: `CashOperationDayMigrationIntegrationTest` (contra PostgreSQL: vuelve a correr el SQL de V22 y los `UPDATE` de V21 sobre datos sembrados dentro de la transacción de la prueba; mueve las tres cajas cerradas de la ventana con anuladas, ajustes, QR, pagos, devoluciones y cobros, compara todas las demás columnas y los saldos antes y después y las ventas por día; no toca una caja abierta, histórica, abierta el 27/10 23:30 o el 3/11, ni una base sin esas cajas), `SaleRepositoryTest`, `FinancialTransactionRepositoryTest`, `DashboardRepositoryTest`, `MigrationIntegrationTest` (las históricas quedan en el día de la planilla), `CashSessionServiceTest`, `SaleServiceTest`, `FinancialTransactionServiceTest`, `PurchaseServiceTest`, `CreditorServiceTest`, `CustomerServiceTest`, `StoreFormatTest`, `FinancialControllerTest`, y en el frontend `store-date.spec.ts`, `sales-table`, `sale-detail-modal`, `transactions-table`, `transactions.component`, `cash-history`, `cash-detail-modal`, `purchase-detail-modal`, `creditor-detail-modal` y `customer-detail-modal`. Comprobación con una copia de la base local (151 cajas, 108 ventas, 1.568 movimientos): después de V21 ninguna fila de las seis tablas tiene un día distinto del de su registro y las ventas y movimientos por día son idénticos a los de antes.
- **CAJ-12 y CAJ-13** Elegir el día y secuencia. Hecho el 2-11-2026 (trabajo 008 de Foundry, spec versión 2). `V23__cash_one_session_per_day.sql`: índice único `uq_cash_sessions_operation_date`, completo si no hay días repetidos y parcial (`WHERE session_number > último repetido`, con `WARNING`, sin mover datos) si los hay; después de desplegar, `SELECT indexdef FROM pg_indexes WHERE indexname = 'uq_cash_sessions_operation_date'` no debe contener `WHERE`. `V24__cash_no_attention_days.sql`: `cash_no_attention_days` (día único, comentario, caja que lo confirmó, quién y cuándo; `CHECK` que rechaza domingos). `POST /api/cash-sessions/open` recibe `operationDate` (nulo es hoy, para una pestaña anterior al despliegue), `noAttentionDays` y `noAttentionComment`. El servidor exige que `noAttentionDays` sea exactamente lo que calcula: así nadie marca un día que no vio. Un día vacío en la lista se rechaza con 400 («Hay un día sin atención vacío; vuelve a abrir el formulario.») antes de tomar el bloqueo y sin escribir nada. `GET /api/cash-sessions/opening-proposal` suma `today`, `minDay`, `lastSessionNumber`, `lastSessionDay`, `todayClosedSessionNumber` y `unresolvedDays`; la pantalla no conoce la regla del domingo. La regla pura está en `CashDaySequence`. `openSession` toma primero un advisory lock de transacción (`CashSessionRepository.lockCashOpening`, como `HistoricalImportRepository.lockImport`), que también toma la reapertura: el índice de caja abierta no alcanza para una carrera entre abrir y reabrir; los índices únicos quedan como última defensa. Mensajes de los días con `StoreFormat.dayMonth` (`d/MM`, como la spec); las marcas siguen en `dd/MM`. Frontend: campo de día y días que faltan en `open-cash-modal`, que también muestra el rechazo del servidor (el banner del POS queda detrás del modal); `openSessionDayLabel`, `weekdayDayLabel` y `shortDayLabel` en `store-date.ts`; marca reutilizable `shared/components/cash-day-mark` en POS, «Registrar venta» y dashboard. La marca mira el reloj cada minuto (un `setInterval` que se limpia al destruir el componente): una caja de hoy con la pestaña abierta la muestra sola al pasar la medianoche de La Paz. Pruebas: `CashDaySequenceTest`, `CashSessionServiceTest`, `CashSessionControllerTest`, `StoreFormatTest`, `CashOpeningIntegrationTest` y `CashOneSessionPerDayMigrationIntegrationTest` (contra PostgreSQL), `MoneyConcurrencyIntegrationTest`, `SerializationLockIntegrationTest`, y en el frontend `store-date.spec.ts`, `open-cash-modal`, `cash-day-mark`, `pos.component` y `register-sale`.
- **CAJ-14** Reabrir la última caja. Hecho el 2-11-2026 (trabajo 008 de Foundry). `V25__cash_session_reopenings.sql`: `cash_session_reopenings` (una fila por reapertura, nunca se actualiza) y `cash_denomination_cuts.reopening_id`: los cortes del cierre deshecho no se borran, quedan atados a su reapertura y la colección `CashSession.cuts` los filtra con `@SQLRestriction`. `POST /api/cash-sessions/{id}/reopen`, permiso `CASH_HISTORY`. `reopenable` de la lista de cajas lo calcula el servidor. Orden de bloqueos: apertura → ajuste → caja → cuenta (T-14). El ajuste de cierre se identifica por su descripción exacta, armada en un solo método al crear y al buscar (la descripción de un ajuste no se edita); antes de tocar saldos se verifica que haya exactamente uno, con el monto y el tipo de la diferencia, y sin diferencia ninguno. La reversión no valida saldo: Caja vuelve a lo que era, aunque sea negativo. `voidTransaction` y `voidCashExpense` siguen rechazando los ajustes: solo este camino anula el de cierre. El efectivo esperado, los reportes y `getOpeningProposal` no cambian: ya excluyen los ajustes o los anulados, y ordenan por cierre real. Frontend: `reopen-cash-modal`, acción «Reabrir» en el historial, bloque «Reaperturas» en `cash-detail-modal`. Pruebas: `CashSessionServiceTest` (rechazos, orden de bloqueos con `InOrder`, saldos, datos que no calzan), `CashReopenIntegrationTest` (contra PostgreSQL: ciclo completo, reabrir dos veces, cortes, reportes, caja siguiente, negativo), `MoneyConcurrencyIntegrationTest` (reaperturas simultáneas, contra una apertura, contra abrir y cerrar otra caja), `FinancialTransactionServiceTest`, `EndpointAuthorizationTest` (T-13) y en el frontend `cash.service.spec.ts`, `reopen-cash-modal`, `cash-history`, `cash-detail-modal` y `cash-expenses`.
