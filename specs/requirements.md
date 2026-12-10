# Akhana — Requerimientos y hoja de ruta

Fuente de verdad del proyecto: **qué** debe hacer el sistema, en qué estado está y qué falta. El **cómo** (endpoints,
migraciones, clases, pruebas, validaciones con la planilla) vive en `specs/<modulo>.md`, con los mismos IDs, y la
historia de cada cambio en git.

Stack: Spring Boot 4.1 (Java 21), Angular 21, PostgreSQL 17.

## 1. Estado

Avance de la V1 al 29-10-2026. Al cerrar cada sesión se actualiza la fila del módulo (una línea) en el mismo commit.

Producción sigue en la V1 (`v1.14.0`). La V2 se publica entera, una sola vez, cuando estén el inventario (sus cuatro
trabajos) y la contabilidad (§3.13); no hay bandera para apagarla, así que todo lo que se mergea desde la V1 sale junto
con ella. Entre un trabajo y otro no se publica nada.

| Módulo | IDs | Estado V1 | Falta para la V1 | Spec |
| --- | --- | --- | --- | --- |
| Base técnica | T-00 a T-19, RG-01 a RG-05 | ✅ Completo | — | §4 |
| Login y usuarios | USR-01 a USR-08 | ✅ Completo | Sin publicar: 2FA para todos los usuarios (USR-08), contraseñas de 12 a 72 caracteres (USR-01), cierre de sesiones al quitar el 2FA o cambiar el rol (094) y código de activación del 2FA con cambio de contraseña al crear un usuario (098) | `users.md` |
| Catálogo | CAT-01 a CAT-04, CAT-06 a CAT-08, CAT-10, CAT-11, CAT-12 | ✅ Completo | — | `product-import.md`, `product-presentations.md`, `barcodes.md`, `product-photos.md` |
| Proveedores y compras | COM-01 a COM-09, COM-11 a COM-14, COM-19 a COM-27 | ✅ Completo | COM-20 a COM-25 publicados en `v1.10.0`, apagados: falta la clave de OpenAI en el VPS | `purchases.md` |
| Deudas y cuentas por cobrar | DEU-01 a DEU-07 | ✅ Completo | Sin publicar: envío pagado por una persona (DEU-02) y pago marcando deudas (DEU-03, DEU-04) | `debts.md` |
| Consumos y ventas al costo | CON-01 a CON-03, CON-05 | ✅ Completo | — | `consumptions.md` |
| Caja | CAJ-01 a CAJ-15 | ✅ Completo | CAJ-12 a CAJ-14 sin desplegar: hasta entonces no abrir ninguna caja en producción; con la primera caja real de un día pasado, revisar que todo cuente para ese día. Sin publicar: reservas sueltas (CAJ-04), conteo guardado (CAJ-15), monto contado obligatorio y «Revisar diferencia» (CAJ-04, CAJ-05) y ventas anuladas fuera del conteo (CAJ-07) | `cash.md` |
| POS y ventas | POS-01 a POS-15, POS-17, POS-18 | ✅ Completo | POS-10 con gramos y total escrito publicado en `v1.11.0`: probar en la caja y en el celular. Sin publicar: redondeo del efectivo a Bs 0.10 y billetes que fijan el monto recibido (POS-04) | `sales.md`, `barcodes.md` |
| Finanzas | FIN-01 a FIN-09 | ✅ Completo | — | `finance.md` |
| Reportes | FIN-10, CON-03 | ✅ Completo | — | `reports.md` |
| Dashboard | DSH-01 a DSH-04 | ✅ Completo | Revisar los números con datos reales en producción | `dashboard.md` |
| Migración | CAT-06, FIN-11 | ✅ Completo | FIN-11 hecha y retirada (quedan los datos); falta el pago de `PED-H00487`; corrección de la caja #142 sin desplegar; conciliación nov-dic 2026 (V34_1) y ajuste del 07-09/12 aplicados a mano en producción | `migration.md` |
| App instalable | MOV-01 a MOV-04 | ✅ Completo | Probar en teléfonos reales la instalación, la zona segura del iPhone y sin conexión; reinstalarla desde el dominio al salir a internet | `mobile.md` |
| Producción | NF-01, NF-02, NF-05, NF-06, NF-07, NF-08, NF-09, NF-10 | ✅ Completo | Salida a internet por Cloudflare Tunnel (NF-02) sin publicar: falta el dominio, el túnel y pasar la caja y los teléfonos a la dirección nueva | `deploy.md` |
| Inventario | INV-01 a INV-22, CAT-05, CAT-14, CAT-15, CON-04, COM-10, COM-28, COM-29, T-04 | V2 | Los cuatro trabajos construidos: 1 (empaques: CAT-15, COM-10, COM-29), 2 (núcleo: kardex, promedio, conteo y arranque: CAT-05, CAT-14, INV-01 a INV-03, INV-05 a INV-12, INV-14, INV-15, INV-18, CON-04, T-04), 3 (bonificaciones y devoluciones: COM-28, INV-13, INV-16, INV-22) y 4 (reposición y análisis: INV-04, INV-17, INV-19 a INV-21). Sin publicar hasta la V2, que sale con la contabilidad | `inventory.md` |
| Contabilidad | CTB-01 a CTB-12, FIN-05 | V2 | Definido; sin construir. Arranca al terminar el conteo del inventario | — |

### 1.1 Las planillas que se reemplazan

La operación vivía en dos Google Sheets: **Akhana Recaudaciones** y **Akhana Pedidos**. Ventas de unos
Bs 2.000–4.000 por día, 880 productos y ~420 pedidos desde abril. Ni las planillas ni la V1 llevan stock.

| Hoja | Qué registra | En el sistema |
| --- | --- | --- |
| Productos | Grupo, proveedor, etiqueta, código, costo, precio | Catálogo, con importación (CAT-06) |
| Ventas | Una fila por producto y día, con costo y utilidad | POS: cada venta es un ticket con el costo de cada línea (POS-05) |
| Cierre de Caja + Conteo | Caja inicial, ingresos, ventas, gastos, salida interna, caja final, sobrante; conteo por billetes | Caja: apertura propuesta, ingresos y retiros, cierre con cortes y ajuste (CAJ) |
| Transacc. + Resumen | Movimientos de Caja, Bisa y Efectivo por categoría | Finanzas (FIN) |
| Pedidos + Detalle Pedidos | Pedidos a proveedores con envío, pago, entrega y líneas | Compras (COM) y Deudas (DEU) |
| Consumos | Productos consumidos en la tienda | Consumos (CON-01) |
| Resumen Ventas / Diario / Transacc. | Tablas dinámicas por día, proveedor, mes y categoría | Reportes (FIN-10, CON-03) |
| HOJITA | Borrador diario | No se migra (P-41) |

## 2. Versión 1: reemplazo de planillas

La V1 sale a producción cuando reemplaza las dos planillas, sin inventario. El stock llega en la V2 y se calcula a partir de las compras, ventas y consumos que la V1 ya registra por producto, sin recapturar nada.

### 2.1 Alcance

Entra en la V1:

- Catálogo con los productos importados de la planilla, incluida la venta por peso con precio por kilo y presentaciones.
- POS y caja, con ingresos y retiros de caja, ajuste automático por sobrante o faltante y caja inicial propuesta desde el cierre anterior.
- Compras (pedidos) con líneas, envío, pagos parciales, estado de pago y de entrega, y pago desde la caja.
- Deudas con personas que pagan pedidos por el negocio (ej. "Mami pagó") y cuentas por cobrar de la tienda amiga.
- Consumos internos y ventas al costo, separados de las ventas normales.
- Ventas sin identificar y de productos de terceros.
- Finanzas con las cuentas Caja, Bisa y Efectivo.
- Historial de ventas y los reportes que hoy dan las tablas dinámicas.
- Dos roles: operador y administrador.
- Migración de productos, saldos y todos los datos de las dos planillas desde su primer registro.

No entra en la V1: stock y kardex, conteo físico, variantes de producto, impresora de tickets (POS-16), facturación y varias tiendas.

### 2.2 Roles

El administrador puede hacer todo; el operador, lo del día a día de la tienda. Los permisos son por pantalla: quien entra a una pantalla puede hacer todo en ella, incluidas sus anulaciones (P-33).

| Acción | Operador | Administrador |
| --- | --- | --- |
| Abrir y cerrar caja | Sí | Sí |
| Registrar ventas | Sí | Sí |
| Registrar pedidos (compras) | Sí | Sí |
| Pagar pedidos desde la caja | Sí | Sí |
| Crear productos y cambiar su costo (precio de compra) | Sí | Sí |
| Cambiar el precio de venta (catálogo o compra) | Sí | Sí |
| Registrar consumos y ventas al costo | Sí | Sí |
| Otros gastos de caja (comida, transporte…) | Sí | Sí |
| Anular ventas y gastos de caja (en el POS) | Sí | Sí |
| Anular pedidos o pagos (en Compras) | Sí | Sí |
| Devoluciones a personas y cobros a la tienda amiga, y sus anulaciones (en Deudas) | Sí | Sí |
| V2 · Existencias, kardex, conteos y «Para pedir» (en Inventario) | Sí | Sí |
| V2 · Devoluciones de clientes (en el POS), bonificaciones y devoluciones a proveedor (en Compras) | Sí | Sí |
| Dashboard, finanzas, reportes (V2: también los de inventario), contabilidad (V2), usuarios | No | Sí |

### 2.3 Criterio para dejar las planillas

- Datos migrados: productos, saldos de cuentas al día del corte y todo el historial de las dos planillas (FIN-11). La única deuda inicial con personas es lo vendido de Mami y todavía no pagado (POS-13, P-42).
- Respaldo diario de la base funcionando y con una restauración probada.

## 3. Requerimientos por versión

Cada requerimiento indica su versión; los **V1** son los necesarios para dejar las planillas. Moneda: bolivianos (Bs), 2 decimales, redondeo HALF_UP; los montos se leen igual en la pantalla y en los mensajes del servidor, como «Bs 1,234.50» (punto decimal y coma de miles; también las cantidades y los kilos, «0.454»), también en la exportación a Excel, y las fechas son días de la tienda (America/La_Paz). Los textos tratan de tú y sin jerga, los contadores van en singular o plural según la cantidad («1 venta», «3 ventas») y una caja se nombra siempre «Caja #N». Todo se opera con el teclado: las listas se eligen con flechas y Enter, al abrir el cobro el foco va a «Monto recibido» (efectivo) o a «Confirmar venta» (QR) y la X de una línea de pedido queda fuera del orden de Tab. Después de cobrar se sigue en Registrar venta, con el carrito vacío, el foco en el buscador y el aviso «Venta N registrada · Ver». El menú empieza en «Inicio» (el tablero) y las categorías de Finanzas se llaman «Categorías de movimientos». En el celular, Historial de ventas, Productos y Pedidos se leen como tarjetas.

### 3.1 Principios transversales · V1

- **RG-01** Nada se borra físicamente: productos, ventas, pedidos, movimientos y usuarios usan baja lógica o anulación. Única excepción: los grupos de productos rápidos (POS-02) se borran físicamente, porque son solo una ayuda visual del POS y no registran nada.
- **RG-02** Todo registro guarda auditoría: quién y cuándo creó, modificó, eliminó o anuló. La genera el servidor, nunca el cliente.
- **RG-03** Toda anulación exige motivo (sin largo mínimo) y revierte su efecto en caja y cuentas (y en stock desde la V2).
- **RG-04** Las validaciones de negocio (unicidad, saldos) viven en el backend; el frontend solo muestra el error: el del formulario dentro de su modal y el de carga o baja en el aviso de la pantalla, con el mensaje del servidor; los toasts son solo para éxitos. Todo error llega al usuario en español, sin detalles técnicos, con el mismo formato (también una dirección que no existe o un método no admitido); dos guardados iguales a la vez responden un conflicto, no un error del servidor, y una operación que espera un bloqueo que no llega responde «Otra operación está en curso, intente de nuevo».
- **RG-05** Toda operación que mueve dinero es atómica: todo o nada, en una sola transacción de base de datos.

### 3.2 Catálogo

- **CAT-01** · V1 — Producto con código y nombre únicos (sin distinguir mayúsculas, excluyendo eliminados), categoría, proveedor, descripción, etiquetas, costo y precio de venta. El costo puede ser 0, con el aviso «Costo 0: toda la venta cuenta como utilidad.»; el precio de venta, redondeado a 2 decimales, debe ser mayor a 0.
- **CAT-02** · V1 — Utilidad fija y porcentual calculadas, de solo lectura; se permite venta a pérdida con advertencia.
- **CAT-03** · V1 — Estados: Activo, Inactivo, Eliminado. Solo los activos se venden.
- **CAT-04** · V1 — Categorías y etiquetas con color, nombre único y baja lógica.
- **CAT-06** · V1 — Importación de productos desde el `.xlsx` de la planilla (Grupo → categoría, Proveedor, Etiqueta, Código, Costo, Precio, «Se vende por»), con pasos Revisar e Importar, listado descargable de filas rechazadas y por qué, y sin duplicar al repetirla. Solo crea productos; las libras de frutos secos entran como presentaciones (CAT-11). Detalle en `product-import.md`.
- **CAT-07** · V1 — El operador puede crear productos y cambiar su costo y su precio de venta, desde el catálogo o al aceptar el precio sugerido en una compra (COM-03). Todo cambio de costo o precio queda registrado con quién y cuándo, y también el costo y el precio iniciales de cada producto, creado desde el formulario o importado (CAT-06). Falta una pantalla que muestre ese historial. Desde la V2, el costo que se cambia es el último costo, no el promedio (INV-06).
- **CAT-08** · V1 — Productos vendidos por peso (frutos secos y Granel, P-31): cada producto indica si se vende por unidad o por kilo; por kilo, el precio es Bs por kilo y la cantidad son kilos con hasta 3 decimales en ventas, compras y consumos. Un producto por unidad solo acepta cantidades enteras.
- **CAT-11** · V1 — Presentaciones de productos por peso: hasta 6 por producto, con nombre, peso fijo y precio fijo opcional (sin él, peso × precio por kilo). El costo siempre es peso × costo por kilo. El POS y Consumos ofrecen las presentaciones y «Otro peso»; los reportes suman kilos. Detalle en `product-presentations.md`.
- **CAT-12** · V1 — Cada producto admite una foto, que quien tiene acceso a Productos sube, cambia o quita. Se guarda reducida y sin metadatos; cambiarla o quitarla conserva el archivo anterior (RG-01). El listado filtra los productos sin foto. Detalle en `product-photos.md`.
- **CAT-10** · V1 — Un producto por unidad puede tener hasta 5 códigos de barras de fábrica (EAN-8, UPC-A o EAN-13), únicos entre productos. Se cargan desde Productos, con una lista de los que faltan, de más a menos vendidos. Quien tiene acceso a Productos los agrega o los quita, y queda quién y cuándo. Detalle en `barcodes.md`.
- **CAT-05** · V2 — Cada producto indica si controla stock. No lo controlan los productos de terceros (POS-13) ni los que se marquen así. Los que ya existían lo controlan desde su primer conteo (INV-18); los nuevos, desde que se crean, con stock 0. Uno que se desmarca deja de mover stock; vuelto a marcar, empieza con su próximo conteo.
- **CAT-14** · V2 — Cada producto tiene una unidad base, en la que se lleva su stock: unidad o kilo (CAT-08). Una vez que el producto movió stock, su unidad no cambia.
- **CAT-15** · V2 — Empaques: cada producto puede tener empaques con su equivalencia en la unidad base (Caja ×12, Display ×24, Saco 25 kg, Bolsa 250 g) y código de barras opcional, único entre productos y empaques. Las presentaciones (CAT-11) pasan a ser empaques. Un empaque marcado «se vende» tiene precio propio: escanearlo lo vende entero y descuenta sus unidades, al costo promedio. Existencias y kardex muestran la equivalencia («40 = 3 cajas + 4»).
- **CAT-09** · Después de la V2 — Productos con variantes (ej. sabor, tamaño) agrupados bajo un producto base; cada variante con su código, costo y precio (P-33). Hasta entonces cada variante es un producto aparte, con su propio stock.

### 3.3 Compras (pedidos) · V1

Detalle en `purchases.md`.

- **COM-01** Proveedores con código y nombre únicos, teléfono, descripción y baja lógica.
- **COM-02** Pedido con número correlativo, proveedor, fecha, líneas (producto, cantidad, costo unitario), costo de envío, total y comentario. El envío se paga como gasto de Transporte vinculado al pedido (P-24), o lo paga una persona (DEU-02). Desde la V2, el envío entra al costo de los productos (INV-07).
- **COM-03** Desde una línea del pedido se puede crear un producto nuevo. Si el costo de la línea difiere del registrado, se muestra una alerta; al confirmar, el costo del producto se actualiza y se propone un precio de venta que mantiene la utilidad porcentual, redondeado hacia arriba al boliviano. Quien registra la compra acepta, edita o mantiene el precio (P-29). Las ventas anteriores no cambian (POS-05).
- **COM-04** Estado de pago calculado desde los pagos: Por pagar, A cuenta o Pagado (el envío no cuenta). Consignación queda por pagar hasta que se registre el pago (P-21).
- **COM-05** Un pedido admite varios pagos, cada uno con fecha, monto (no mayor al saldo) y origen: Caja, otra cuenta o una persona que pagó por el negocio (DEU-02).
- **COM-06** Un pago desde la caja genera un gasto de Caja con categoría Pedido vinculado al pedido y baja el efectivo esperado. Los movimientos de un pedido solo se gestionan desde Compras.
- **COM-07** Entrega con tipo (en puerta, terminal, en tienda), estado (pendiente, entregado) y fecha.
- **COM-08** Vista de pedidos por pagar con saldo por pedido, por proveedor y total.
- **COM-09** Un pago se corrige anulándolo con motivo y un pedido, anulándolo o editándolo (COM-11); la anulación revierte el dinero y no se hace si hay movimientos de una caja cerrada.
- **COM-10** · V2 — Las cajas son empaques del producto (CAT-15), sin producto Caja ni «Abrir caja». Las cajas que en la V1 son productos aparte pasan a empaques: el sistema propone cuáles y una persona confirma cada una; sus ventas y compras pasadas no cambian.
- **COM-11** Un pedido registrado (no anulado ni histórico) se edita en cualquier estado de entrega o pago, con motivo obligatorio: cabecera, entrega, envío y líneas (agregar lo que llegó sin pedirse, cambiar cantidad o costo, quitar lo que faltó con baja lógica), con producto nuevo y precio sugerido como en COM-03 (P-51).
- **COM-12** Al editar, el total de las líneas no puede quedar menor a lo pagado (se anula antes el pago); cambiar el envío, con alerta, anula su gasto (o lo que pagó la persona) y registra otro, y se rechaza si fue en una caja cerrada. Cada edición guarda quién, cuándo, motivo y qué cambió, visible en el detalle.
- **COM-13** · V1 — Al registrar o editar un pedido se ve el precio de venta actual de cada producto, en el buscador y en la tabla de líneas. Es solo una referencia: no se edita, no se guarda en el pedido y no cambia el costo, el total ni el precio del producto. El precio se sigue cambiando solo como dice COM-03.
- **COM-14** Al registrar o editar un pedido, la cantidad de cada línea se cambia con botones − y +, como en el POS, o escribiéndola. El − no baja del mínimo ni quita la línea; la línea se quita con su X. Los campos de cantidad, costo unitario, costo de envío y monto pagado no muestran las flechitas del navegador.
- **COM-19** · V1 — Al registrar un pedido, elegir el origen del pago inicial llena el monto con la suma de las líneas, y la sigue mientras no se escriba otro monto. El envío se sigue pagando aparte (P-24).
- **COM-20** · V1 — Desde el texto de WhatsApp o la foto de una factura, el servidor pide la lectura a OpenAI y abre el formulario de pedido lleno; nada se registra hasta que una persona lo confirma. La clave solo vive en el servidor; sin ella, Desde foto y Desde texto no aparecen. Mismo permiso que Compras (P-60).
- **COM-21** · V1 — Las líneas leídas se emparejan en el servidor con el mismo buscador del POS (POS-01), sin enviar el catálogo a OpenAI, y con los productos del proveedor primero; en Desde texto se puede elegir el proveedor antes de leer. Solo elige solo un producto del proveedor conocido, con todas sus palabras y el tamaño exacto; un error de escritura, otro tamaño o un producto de otro proveedor solo se sugieren, como los que tienen más palabras en común cuando ninguno las tiene todas. Si no es claro el producto, se elige entre las sugerencias, se busca, se crea o se quita la línea (P-63).
- **COM-22** · V1 — Un pedido desde texto usa los costos del sistema, queda con entrega pendiente y «costo por confirmar», con su monto como estimado en Pedidos y Por pagar, hasta pulsar «Llegó la mercadería» y registrar lo que vino y sus precios reales, con foto o a mano (COM-11, COM-12). Una foto sin pedido pendiente crea un pedido entregado; con un pedido pendiente de ese proveedor, primero ofrece completarlo (P-61).
- **COM-23** · V1 — La foto de una factura se guarda reducida con su pedido, sin metadatos, una por pedido, con copia diaria fuera del VPS (NF-08). Una foto sin registrar no se guarda.
- **COM-24** · V1 — Se guarda con el pedido lo que leyó la IA, para compararlo con lo confirmado.
- **COM-25** · V1 — Tope de US$10 al mes, contando también las lecturas fallidas. Al llegar, Desde foto y Desde texto se apagan hasta el mes siguiente y el formulario a mano sigue igual. El administrador ve el gasto del mes.
- **COM-26** · V1 — El listado de pedidos muestra siempre el resultado del último filtro o búsqueda: una respuesta anterior que llega tarde no lo reemplaza.
- **COM-27** · V1 — Reintentar el registro de un pedido nuevo no lo duplica: el formulario crea un id al abrirse y lo repite en sus reintentos, y el servidor responde como en POS-18.
- **COM-28** · V2 — Líneas de bonificación, de un producto que ya está en el pedido (12 + 1) o de uno que no estaba: llevan cantidad y empaque, no suman al total ni a lo que se debe y no reciben parte del envío (INV-22). Lo que llegó de más sin cobrarse se registra así al editar (COM-11), y la lectura (COM-20) propone como bonificación lo que la factura o el mensaje marca así o trae con precio 0.
- **COM-29** · V2 — Cada línea del pedido elige su empaque (CAT-15), con cantidad y costo por empaque; se ve el costo por unidad base y el stock suma en unidades base (2 cajas ×12 de Bs 120 = 24 unidades a Bs 10).

### 3.4 Deudas y cuentas por cobrar · V1

Detalle en `debts.md`. Los saldos no se guardan: se calculan desde los registros activos y nunca quedan negativos.

- **DEU-01** Personas a las que el negocio puede deber dinero (ej. Mami), con nombre único, teléfono, descripción y baja lógica; no se dan de baja con deuda.
- **DEU-02** Un pago de pedido hecho por una persona marca el pedido como pagado (o a cuenta) y aumenta la deuda con ella, sin movimiento de dinero. El envío de un pedido también lo puede pagar una persona: sube su deuda y no cuenta para el estado de pago (COM-04).
- **DEU-03** A la persona se le paga marcando sus deudas pendientes, cada una completa: el monto es la suma de lo marcado. Sale de Caja o de una cuenta y baja la deuda sin superarla; las ventas de sus productos (POS-13) van como Pago a tercero y los pedidos y envíos como gasto Pedido (P-34). Solo se anula desde Deudas, y lo pagado no se anula mientras su devolución siga (P-65, P-66).
- **DEU-04** Saldo por persona, sus deudas pendientes y el historial de pagos, envíos, ventas y devoluciones con el saldo después de cada registro; cada deuda se ve pagada (con el día) o pendiente, y cada devolución dice qué pagó.
- **DEU-05** Una venta al costo puede quedar total o parcialmente a crédito de un cliente registrado; solo la venta al costo admite crédito (P-12).
- **DEU-06** Los cobros se registran en Caja o en la cuenta QR, bajan el saldo sin superarlo y son un ingreso con categoría Venta (P-34). Anular un cobro no deja la cuenta en negativo (en 0,00 sí), como en FIN-06.
- **DEU-07** Saldos por cobrar por cliente, con historial de ventas al costo y cobros; las pagadas en el momento se ven «pagadas» sin cambiar el saldo (P-49).

### 3.5 Consumos y ventas al costo · V1

Detalle en `consumptions.md`.

- **CON-01** Consumo interno: productos y cantidades valorados al costo del momento, con «Para quién» y comentario. No mueve dinero ni pasa por Caja (P-35, P-36).
- **CON-02** Venta al costo desde el POS: precio igual al costo, utilidad cero, sin descuentos ni productos con costo 0, con comentario opcional. Es para cualquiera (P-39), se paga en el momento o queda a crédito (DEU-05) y propone «Sin cliente» (P-49). Regalos y roturas son ventas al costo. En una venta al costo, el buscador y los productos rápidos muestran el costo.
- **CON-03** Los reportes muestran por separado ventas normales, ventas al costo y consumos.
- **CON-04** · V2 — Consumos y ventas al costo generan salidas de stock.
- **CON-05** · V1 — Al registrar un consumo se ve el precio de venta de cada producto, en el buscador y en la tabla de líneas. Es solo una referencia: no se edita, no se guarda y no cambia el valor del consumo, que sigue siendo al costo (CON-01, P-27, P-35).

### 3.6 Caja · V1

Detalle en `cash.md`.

- **CAJ-01** No se puede vender sin una caja abierta.
- **CAJ-02** Apertura con monto inicial ≥ 0 y comentario opcional.
- **CAJ-03** Efectivo esperado = monto inicial + ventas en efectivo + ingresos de caja − gastos, devoluciones a clientes (INV-13) y pagos de pedidos desde caja − retiros. Los ajustes de apertura y cierre no cuentan. Una salida de Caja que supera el esperado se avisa sin bloquear.
- **CAJ-04** Cierre con monto contado obligatorio: empieza vacío y sin monto no se cierra (un 0 escrito a mano sí vale); arqueo opcional por cortes (Bs 200, 100, 50, 20, 10, 5, 2, 1, 0,50, 0,20, 0,10) en "caja" y "reserva", más dos montos sueltos «Reserva billetes» y «Reserva monedas»; si se carga, cortes + reservas deben sumar el monto contado (1.000 en cortes + 150 + 200 = 1.350).
- **CAJ-05** Se muestra la diferencia (contado − esperado) antes de confirmar; se permite cerrar con diferencia. Si supera Bs 20, pasa antes por «Revisar diferencia», con el ajuste que se registrará; el aviso final va en ámbar si hubo diferencia.
- **CAJ-06** Una caja cerrada es inmutable: no recibe movimientos y no se reabre, salvo la última con motivo (CAJ-14).
- **CAJ-07** Historial de cajas con detalle de apertura, ventas por método, gastos, pagos de pedidos, retiros, cierre y cortes. La cantidad de ventas de una caja no cuenta las anuladas.
- **CAJ-08** Ingreso y retiro de caja ("salida interna") desde el POS como transferencia entre Caja y otra cuenta, con comentario obligatorio; se anula solo mientras su caja esté abierta.
- **CAJ-09** Al cerrar, la diferencia se registra automáticamente como ajuste (sobrante o faltante) en la cuenta Caja, para que su saldo coincida con lo contado.
- **CAJ-10** La apertura propone como monto inicial el cierre anterior (en la primera caja, el saldo de Caja); si se cambia, el comentario es obligatorio y la diferencia con el saldo de Caja se registra como ajuste, que no se anula.
- **CAJ-11** Cada caja tiene un día de operación, el elegido al abrirla (CAJ-12); sus ventas y todo lo vinculado a ella o a sus ventas cuentan para ese día aunque se carguen pasada la medianoche o la caja se cierre al día siguiente, y la fecha y hora reales se siguen viendo. Historial de ventas (POS-09), reportes (FIN-10), dashboard (DSH-01 a DSH-03), movimientos de Finanzas y historiales de Compras y Deudas usan ese día; la caja inicial propuesta (CAJ-10) y el efectivo esperado (CAJ-03) no cambian. Las cajas #146, #147 y #148 se corrigen una vez al 28, 29 y 30/10.
- **CAJ-12** Al abrir una caja se elige su día de operación: hoy por defecto, o un día anterior con comentario. Nunca un día futuro, ni uno igual o anterior al de la última caja. No hay límite de días atrás. El día no cambia después de abrir.
- **CAJ-13** Las cajas van en secuencia. No se abre el día D si queda atrás un día que no es domingo sin caja y sin la marca «sin atención». Quien abre la caja confirma esa marca con un comentario.
- **CAJ-14** La última caja cerrada se puede reabrir con motivo, mientras no se haya abierto otra después: se anula el ajuste de su cierre y queda registrado lo que el cierre tenía. Es la única excepción a CAJ-06.
- **CAJ-15** Lo escrito en el cierre (cortes, reservas, modo, monto y comentario) queda guardado en el navegador de ese equipo aunque se cierre el modal o se recargue la página; se borra al cerrar la caja.

### 3.7 Punto de venta · V1

Detalle en `sales.md`.

- **POS-01** Buscador de productos activos; seleccionar uno repetido suma cantidad en lugar de duplicar la línea. Enter agrega el producto del código escrito. Todos los buscadores de productos buscan por código, nombre, proveedor, categoría y etiqueta, sin tildes, en cualquier orden y con errores de tipeo, y muestran todos los resultados por relevancia, con el proveedor de cada uno. También encuentran el código de barras, solo cuando está completo y es exacto.
- **POS-02** Productos rápidos en grupos configurables con orden por arrastrar y soltar. Solo muestran productos activos: uno desactivado o eliminado después de agregarlo deja de verse. Borrar un grupo lo borra de verdad (excepción a RG-01).
- **POS-03** Descuento por unidad (0 ≤ descuento ≤ precio) y descuento general (≤ subtotal). «Otro peso» no lleva descuento por unidad: se cambia su total (POS-10).
- **POS-04** Pago en efectivo (con cambio y monto recibido ≥ total), QR (a la cuenta QR, hoy Bisa) o mixto, con efectivo y QR mayores a 0. El efectivo se cobra redondeado a Bs 0.10, al más cercano, y el redondeo queda en el total de la venta; en el mixto, la parte en efectivo va en múltiplos de Bs 0.10 y el QR lleva los centavos. Los botones de billete fijan el monto recibido («Exacto» y solo los billetes que cubren lo que hay que cobrar).
- **POS-05** La venta guarda una copia del nombre, código, precio **y costo** de cada producto al vender, para que la utilidad histórica no cambie.
- **POS-06** Numeración de venta única y correlativa. En desarrollo los números saltan porque las pruebas consumen las secuencias; en producción no.
- **POS-07** Anulación con motivo mientras la caja de la venta esté abierta (operador y administrador, P-33); como en FIN-06, ninguna cuenta puede quedar en negativo (en 0,00 sí).
- **POS-08** Detalle de venta de solo lectura (ítems, descuentos, pagos, auditoría de anulación), reutilizable en POS e historial.
- **POS-09** Historial de ventas paginado con filtros por fecha (día de operación, CAJ-11), estado, tipo de venta, método de pago y usuario.
- **POS-10** Venta por peso: cantidades decimales en kilos y presentaciones del producto (CAT-11). «Otro peso» se escribe en kilos o gramos y su total se puede cambiar al centavo, hacia arriba o hacia abajo (P-64).
- **POS-11** Línea libre: productos especiales del catálogo, sin inventario, que piden nombre y precio al vender. Sin descuento por unidad, productos rápidos, presentaciones ni venta al costo; el descuento general se reparte solo entre las líneas normales (P-44). Llevan categoría y proveedor reales (P-50).
- **POS-12** Venta sin identificar: la línea con «Producto sin identificar» queda «por asignar»; después, desde el historial, se le asigna una sola vez el producto real y su costo actual, mostrando antes la utilidad que tendrá la línea, con auditoría y sin cambiar el monto ni la caja (única excepción a T-07). La que nunca se identifique se cierra como «sin identificar definitivo»: suma al total en una columna aparte «Sin identificar» y no cuenta en la utilidad.
- **POS-13** Venta de productos de terceros (hoy, de Mami): producto especial con su dueña (DEU-01); el costo de la línea es igual al precio y cada venta suma a la deuda con ella, que se le paga con «Pago a tercero» (DEU-03). Los reportes la muestran aparte, fuera de las ventas y la utilidad de la tienda.
- **POS-14** En el POS, vaciar la cantidad de una línea o escribir 0 no la quita; al salir del campo vuelve a la última cantidad válida. La línea se quita con el − al llegar a 0 o con su X.
- **POS-15** En la pantalla de venta, un escaneo con el lector USB agrega el producto por coincidencia exacta, esté donde esté el cursor y sin cambiar ningún campo. Un código desconocido solo avisa. Detalle en `barcodes.md`.
- **POS-16** · Después de la V2 — Impresión de ticket de venta, en un trabajo aparte del inventario.
- **POS-17** Con la conexión lenta o caída, el POS y la venta no confunden «no se pudo saber» con «no hay»: una falla de red o del servidor no da la caja por cerrada ni saca de la venta, y el catálogo, los productos rápidos y las ventas, gastos e ingresos/retiros de la sesión dicen que están cargando o, si fallan, ofrecen reintentar. Lo que sí confirma el servidor manda: la caja cerrada se muestra cerrada, y el servidor valida la caja al vender y al anular.
- **POS-18** Reintentar un cobro no duplica la venta: cada venta lleva un id que la pantalla crea al abrir el cobro y repite en sus reintentos. Si ya existe, el servidor devuelve esa venta sin mover dinero; con otro total u otra cantidad de líneas, la rechaza. Sin respuesta (red o 5xx), la pantalla avisa que pudo quedar registrada y deja volver a cobrar.

### 3.8 Dinero (finanzas) · V1

Detalle en `finance.md`, `reports.md` y `migration.md`.

- **FIN-01** Cuentas Caja, Bisa y Efectivo, cada una con color y saldo inicial (0 o más) registrado como movimiento; el nombre es único entre las cuentas activas, sin distinguir mayúsculas, y el de una eliminada se puede reutilizar. El saldo al corte se carga una sola vez desde Finanzas → Cuentas, mientras la cuenta no tenga otros movimientos.
- **FIN-02** La cuenta Caja es única, no se elimina y solo recibe ingresos por ventas, ajustes de cierre, transferencias o cobros a la tienda amiga (DEU-06).
- **FIN-03** Exactamente una cuenta marcada para cobros QR en todo momento.
- **FIN-04** Una cuenta solo se elimina con saldo 0 y si no es Caja ni la cuenta QR.
- **FIN-05** Categorías de ingreso y gasto, iniciando con las de la planilla: Venta, Otro ingreso, Pedido, Consumo, Comida, Transporte, Otro gasto, Retiro caja, Depósito, Utilidad (retiro del dueño), Ajuste y Pago a tercero (POS-13). Desde la V2 (CTB): «Utilidad (retiro del dueño)» pasa a llamarse Sueldos, también en lo pasado, porque todo pago por trabajo, de un socio o no, es sueldo y no hay retiro de utilidades; se suman Alquiler, Servicios, Impuestos (la cuota del RTS), Equipo y mejoras (va al activo, sin depreciación) y Devolución (INV-13; ya creada con el inventario, como la de ingreso Devolución de proveedor de INV-16), y cada categoría de gasto se marca fija o variable (al inicio, fijas: Alquiler, Sueldos, Servicios e Impuestos).
- **FIN-06** Ingresos y gastos manuales, transferencias con validación de saldo suficiente (también al anular una transferencia o un ingreso), anulación auditada. Un movimiento manual no usa las categorías que registra el sistema (Pedido, Pago a tercero, Ajuste, Venta, Devolución y Devolución de proveedor); Transporte sí.
- **FIN-07** Cada venta genera automáticamente sus ingresos (efectivo a Caja, QR a la cuenta QR); esos movimientos no se editan desde Finanzas.
- **FIN-08** El saldo de una cuenta es la suma de sus movimientos activos (ver T-04). Los movimientos se muestran con su tipo en español (Venta, Gasto de caja, Pago de pedido, Transferencia…) y con signo: en una cuenta, la transferencia que sale va con − y la que entra con +. Las dos categorías «Ajuste» se leen «Ajuste (ingreso)» y «Ajuste (gasto)».
- **FIN-09** Resumen con saldo por cuenta y saldo consolidado.
- **FIN-10** Reportes (solo Administrador): ventas por día (desde la V2, con devoluciones y ventas netas, INV-13); ventas, cantidad y utilidad por proveedor y mes; movimientos por categoría y mes; totales de ventas y utilidad por mes; consumos al costo. Cada uno exportable a Excel. Detalle en `reports.md`.
- **FIN-11** ✅ Hecha y retirada: quedan los datos marcados «Histórico» y `HistoricalImport`; ya no hay pantalla ni permiso. Migración histórica, una sola vez, de todos los datos de las dos planillas (ventas, movimientos, cierres de caja, pedidos con líneas, pagos y entrega, y consumos) desde su primer registro. Entran marcados «Histórico», de solo lectura, alimentan los reportes y no alteran saldos ni cajas; los saldos de hoy entran como saldo al corte (FIN-01). Cada día de Ventas es una venta histórica (P-32). Correcciones posteriores: tres ingresos de la caja #142 que eran parte de su sobrante, y la conciliación con el banco de nov-dic 2026 (cuenta Anticipo Mami). Detalle en `migration.md`.

### 3.9 Usuarios y permisos · V1

Detalle en `users.md`.

- **USR-01** Usuario con nombre completo y nombre de usuario inmutable y único sin distinguir mayúsculas; contraseña nueva de 12 a 72 caracteres y hasta 72 bytes (el máximo de BCrypt), distinta del nombre de usuario, con hash BCrypt; las guardadas antes siguen sirviendo.
- **USR-02** Permisos controlados en el frontend (menú, rutas) y en el backend (cada endpoint).
- **USR-03** Un usuario dado de baja pierde el acceso de inmediato, aunque tenga una sesión abierta.
- **USR-04** Nadie puede darse de baja a sí mismo ni eliminar al último administrador, tampoco con dos bajas a la vez.
- **USR-05** Dos roles, Operador y Administrador, con permisos por pantalla según la tabla 2.2 (P-33). Cambiar el rol de un usuario cierra sus sesiones abiertas.
- **USR-06** El primer administrador se crea desde variables de entorno solo si no hay usuarios y debe cambiar la contraseña en su primer ingreso. Cualquier usuario puede cambiar su contraseña indicando la actual; una actual incorrecta cuenta como fallo del login (USR-07).
- **USR-07** El login se bloquea tras varios intentos fallidos de un usuario desde una IP, o de una IP con cualquier usuario, con un mensaje que no revela si el usuario existe (T-19). Un usuario bloqueado desde una IP sigue entrando desde otra, salvo en el código del 2FA: 10 códigos malos en una hora, desde cualquier IP, bloquean ese paso para ese usuario durante una hora. El tiempo de respuesta no revela si el usuario existe.
- **USR-08** Todo usuario, operador o administrador, entra con la contraseña y un código de una app autenticadora (2FA), que activa con un QR en su primer ingreso. Un usuario nuevo debe cambiar la contraseña al entrar, y para activar el 2FA necesita un código de 8 dígitos y un solo uso que le entrega en persona el administrador que lo creó, le quitó el 2FA o le generó uno nuevo; vale 24 horas. Sin ese código no se activa. Los usuarios de antes de este cambio lo activan una vez sin código, y el primer administrador también, mientras ningún administrador tenga el 2FA activo. Si pierde el teléfono, otro usuario con permiso de Usuarios se lo quita, con quién y cuándo, y eso cierra sus sesiones abiertas; nadie se lo quita a sí mismo.

### 3.10 Inventario · V2

Pantallas (P-33): un grupo Inventario con Existencias, Kardex, Conteo, Para pedir y Reportes de inventario. La devolución de cliente va en el POS, las bonificaciones y la devolución a proveedor en Compras y los empaques en Productos (tabla 2.2).

- **INV-01** Existencia actual por producto con control de stock, calculada desde un libro de movimientos (kardex), nunca editada a mano.
- **INV-02** Movimientos: carga inicial, entrada al marcar el pedido Entregado, bonificación, salida por venta, venta al costo y consumo, devolución de cliente y a proveedor, reingreso por anulación y ajustes con motivo (merma, rotura o vencimiento sin nadie que pague, sobrante). La rotura que alguien paga sigue siendo venta al costo (P-39).
- **INV-03** Kardex valorado por producto y rango de fechas: cantidad, costo unitario y valor de cada movimiento, y el saldo en cantidad y costo promedio después de cada uno.
- **INV-04** Stock mínimo sugerido: venta diaria de los últimos 60 días × días que tarda el proveedor (de la fecha del pedido a la de entrega, promedio de sus últimos 5 pedidos entregados; sin ellos, 7) + 7 días de venta de colchón, todo configurable. El mínimo fijado a mano manda.
- **INV-05** Conteo desde el celular, por categoría o producto, con el lector o la cámara y a ciegas, en empaques y sueltas («3 cajas + 4»). Lo esperado se toma al escribir cada cantidad; quien cuenta ve la diferencia en unidades y Bs y confirma, con quién y cuándo, y eso genera los ajustes.
- **INV-06** Costo promedio ponderado (P-07): cada entrada mezcla su costo con lo que hay y cada salida sale al promedio del momento, que es el costo de la línea (POS-05, T-07). Con stock en cero o negativo, la entrada fija el promedio. Se sigue guardando el último costo para el precio sugerido (COM-03); cambiar el costo a mano (CAT-07) cambia solo el último costo. La alerta de costo de Compras y el costo que propone cada línea usan el último precio del proveedor; al confirmar la alerta, el último costo queda con el envío (INV-07).
- **INV-07** Costo puesto en tienda (P-24): el envío del pedido, lo pague la tienda o una persona (DEU-02), se reparte entre sus líneas según su valor. El envío registrado después de la entrega se suma al valor de lo que queda del producto; si no queda, va al costo de ventas del mes. El precio sugerido usa este costo: el proveedor cobra Bs 10, con el envío sale Bs 11 y el último costo queda en 11.
- **INV-08** La fecha de cada movimiento la pone el servidor: nada entra con fecha pasada y toda corrección es un movimiento por la diferencia, hoy.
- **INV-09** Productos por kilo: el stock va en kg con 3 decimales; una presentación descuenta su peso y «Otro peso», lo escrito (POS-10).
- **INV-10** Si una venta, venta al costo o consumo lleva más de lo que hay, la caja pregunta «No hay stock registrado de <producto> (quedan N). ¿Vender igual?»; confirmada, la venta queda marcada («Sin stock registrado» en su detalle y en el historial) y el producto pasa a «Stock negativo, por revisar» (P-06).
- **INV-11** El POS muestra «Quedan N» junto a cada producto con control de stock, al buscarlo y en su línea.
- **INV-12** La venta sin identificar (POS-12) no mueve stock hasta que se asigna el producto, y entonces sale al promedio de ese momento. Las líneas libres (POS-11) y los productos de terceros (POS-13) no mueven stock.
- **INV-13** Devolución de cliente, con la caja abierta (P-09): producto, cantidad y monto, sin buscar la venta. El dinero sale en efectivo de Caja con la categoría de sistema Devolución y resta de las ventas del día en «Devoluciones». Se elige si el producto vuelve a la venta (entra al promedio del momento) o es merma. Se anula con motivo mientras su caja esté abierta.
- **INV-14** Un pedido Pendiente se ve como «por llegar» junto al stock. Marcarlo Entregado suma; volverlo a Pendiente o anularlo resta, con aviso aunque el stock quede negativo; editar uno entregado (COM-11) mueve solo la diferencia.
- **INV-15** Lo que llega en consignación es de Akhana desde que llega: suma al stock y a su valor, y queda como deuda con el proveedor (P-21).
- **INV-16** Devolución a proveedor, ligada a su pedido entregado: sale del stock al costo de esa línea. Si el pedido no está pagado, baja su saldo; si ya lo está, se elige en cada caso saldo a favor, que el siguiente pedido a ese proveedor toma solo como pago, o dinero devuelto, como ingreso en una cuenta que no es Caja. Con devoluciones activas el pedido no se anula ni vuelve a Pendiente.
- **INV-17** Conteo cíclico: cada día el sistema propone qué contar según la utilidad de los últimos 90 días (los A, 80 % de la utilidad, cada 2 semanas; los B, el 15 % siguiente, cada mes; los C, cada trimestre) y mide la exactitud del inventario.
- **INV-18** Arranque por categorías: cada producto que ya existía empieza a controlar stock con su primer conteo, que es su carga inicial al costo de ese día; antes, la caja no avisa y la venta toma el costo como en la V1.
- **INV-19** Para pedir: lista por proveedor de lo que está bajo el mínimo, contando lo que está por llegar, con la cantidad sugerida que llega al mínimo más 14 días de venta (configurable), redondeada hacia arriba al empaque de la última compra. Arma el pedido pendiente, con costo por confirmar, y el texto para WhatsApp al teléfono del proveedor; sin teléfono, el texto se copia.
- **INV-20** Alertas en el panel: bajo mínimo, stock negativo por revisar, sin ventas ni consumos en 90 días (con su valor en Bs) y conteos de hoy.
- **INV-21** Reportes de inventario, exportables a Excel: valor a costo y a precio de venta, días de cobertura, rotación y utilidad por cada Bs en stock, por producto, categoría y proveedor.
- **INV-22** Lo bonificado (COM-28) entra al marcar el pedido Entregado a costo 0 y baja el promedio (12 a Bs 10 + 1 = 13 a Bs 9,23). No cambia el último costo ni dispara la alerta de costo: el precio sugerido usa lo pagado.

### 3.11 Dashboard · V1

Detalle en `dashboard.md`. Solo Administrador (permiso propio, P-33) y su pantalla de inicio; el operador sigue entrando al POS.

- **DSH-01** Indicadores del período (hoy, semana, mes o rango): ventas, utilidad, margen, tickets y ticket promedio de las ventas normales, con el cambio contra el período anterior; al costo y consumos aparte.
- **DSH-02** Ventas y utilidad por día del período junto al período anterior, y cómo se cobró (efectivo, QR, crédito).
- **DSH-03** Top 10 de productos y de proveedores por venta o por utilidad, y gastos por categoría sin transferencias.
- **DSH-04** Ahora mismo: estado de la caja abierta, saldo por cuenta y total, por pagar a proveedores, por devolver a personas y por cobrar.

### 3.12 App instalable · V1

Detalle en `mobile.md`. Admin instalado en el teléfono, no un sistema aparte; sigue sin modo sin internet (P-14).

- **MOV-01** Admin se puede instalar en la pantalla de inicio de Android e iPhone, con nombre «Akhana» e ícono de la tienda, y abre sin la barra del navegador.
- **MOV-02** Instalado, el Dashboard abre en Hoy y muestra «Ahora mismo» (DSH-04) antes de los demás bloques. En el navegador sigue como hasta ahora: mes en curso y el orden actual.
- **MOV-03** Si no se llega al servidor, la app instalada muestra una página propia que dice qué revisar.
- **MOV-04** Instalar la app no cambia lo que cada usuario puede ver o hacer (USR-05, P-33), ni las sesiones (T-19).

### 3.13 Contabilidad · V2

Para decidir, no para presentar al SIN: sin depreciación ni formatos del SIN, con libros exportables por si los pide un contador (P-68). Pantallas (P-33): un grupo Contabilidad, solo del administrador, con Resultados, Balance, Libros y Cierre de mes.

- **CTB-01** Asientos de partida doble generados solos desde los hechos: ventas, compras, pagos, consumos, devoluciones, ajustes de stock y movimientos de Finanzas. No hay asientos a mano: se corrige anulando el hecho y registrándolo de nuevo.
- **CTB-02** Cada asiento cuadra por una regla de la base, apunta al hecho que lo generó, así no se duplica, y nunca se edita: anular es el asiento inverso (RG-01, RG-03).
- **CTB-03** Las ventas se resumen en un asiento por caja; el detalle queda en la venta y el kardex. Las ventas de terceros (POS-13) van contra la deuda con su dueña, fuera de los ingresos.
- **CTB-04** Plan de cuentas chico con la numeración boliviana (1 Activo, 2 Pasivo, 3 Patrimonio, 4 Ingresos, 5 Costos y gastos). Caja, Bisa y Efectivo son cuentas contables y cada categoría de Finanzas apunta a una cuenta. Un solo patrimonio (P-69).
- **CTB-05** Arranca el primer día del mes siguiente al conteo completo (INV-18), con un asiento de apertura: saldos de las cuentas, inventario contado, lo que se cobra (DEU-07), deudas con personas (DEU-04) y pedidos por pagar (COM-08); el patrimonio es la diferencia.
- **CTB-06** Un administrador cierra cada mes a mano. Un mes cerrado no recibe asientos ni se reabre; lo que se corrija después entra en el mes abierto.
- **CTB-07** Conciliación cada noche, con aviso en el panel y a la vista al cerrar el mes: cada cuenta de Finanzas contra su cuenta contable, el kardex contra Inventario, las deudas con personas contra su cuenta y los pedidos por pagar contra Proveedores.
- **CTB-08** Estado de resultados del mes: ventas netas (sin devoluciones), costo de ventas (con envío), utilidad bruta, mermas, consumos, gastos fijos y variables y utilidad neta, contra el mes anterior y el mismo mes del año pasado. Los meses anteriores al arranque solo comparan ventas y utilidad bruta, que vienen de la V1.
- **CTB-09** Balance: caja y bancos, inventario, por cobrar, saldo a favor con proveedores y equipo y mejoras; proveedores y personas por pagar; y el patrimonio.
- **CTB-10** Punto de equilibrio: los gastos fijos del mes divididos entre el margen bruto dan las ventas necesarias, por día de atención y con el avance del mes.
- **CTB-11** Margen de reposición: productos cuyo precio ya no cubre el último costo puesto en tienda más su utilidad porcentual de siempre (CAT-02), ordenados por los Bs en juego.
- **CTB-12** Libro Diario, Mayor y Balance de sumas y saldos de cada mes, exportables a Excel y PDF.

## 4. Requerimientos técnicos y de seguridad

Salieron de la revisión del código (T-00, 25-10-2026). Los V1 están hechos; el detalle de cada uno está en la spec indicada.

| ID | Requerimiento | Versión | Detalle |
| --- | --- | --- | --- |
| T-00 | Revisión del código existente (servicios, esquema, pruebas). | V1 | — |
| T-01 | Flyway como única forma de cambiar el esquema; `ddl-auto=validate`. Nunca se edita una migración aplicada. | V1 | `CLAUDE.md` |
| T-02 | El esquema sale solo de las migraciones; no hay `schema.sql` a mano. | V1 | — |
| T-03 | Secretos solo por variables de entorno; sin ellas el backend no arranca. Sin usuarios sembrados salvo el primer admin (USR-06). | V1 | `users.md` |
| T-05 | Movimientos de dinero inmutables: solo se editan descripción, notas y categoría; lo demás se corrige con anulación y nuevo registro. | V1 | `finance.md` |
| T-06 | Número de venta por secuencia con índice único; una sola caja abierta garantizada por la base. | V1 | `sales.md` |
| T-07 | Costo de cada línea de venta guardado al vender y no modificable (POS-05). | V1 | `sales.md` |
| T-08 | Un solo modelo de permisos: roles que agrupan permisos por pantalla. | V1 | `users.md` |
| T-10 | Las cuentas Bisa y Efectivo no se siembran con saldo en el esquema; el saldo al corte se carga desde la app (FIN-01). | V1 | `finance.md` |
| T-11 | Cantidades decimales (3 decimales) en ventas, compras y consumos. | V1 | `sales.md` |
| T-13 | Cada endpoint exige el permiso de su pantalla, con prueba que recorre todos los endpoints. | V1 | `users.md` |
| T-14 | Toda operación de dinero bloquea la caja y las cuentas que toca, en orden fijo (bloqueo de apertura, solo al abrir o reabrir caja → movimiento o documento → caja → persona o cliente → cuentas por id → desde la V2, stock de los productos por id), con prueba concurrente. | V1 | `cash.md` |
| T-15 | Un único cálculo de efectivo esperado (CAJ-03) usado por todos los servicios. | V1 | `cash.md` |
| T-16 | Los movimientos de la cuenta Caja exigen caja abierta y se vinculan a ella; los de una caja cerrada no se editan ni anulan. | V1 | `cash.md` |
| T-17 | La venta falla si falta su cuenta o su categoría (RG-05). | V1 | `sales.md` |
| T-18 | Montos con escala 2 en el servidor, motivo obligatorio en toda anulación, saldo inicial no anulable y fecha puesta por el servidor (salvo FIN-11). | V1 | `finance.md` |
| T-19 | Límite de intentos de login por usuario desde cada IP y por IP, y token de 12 h que deja de valer al cambiar la contraseña (USR-07). | V1 | `users.md` |
| T-04 | Saldos y existencias derivados de su libro de movimientos; lo guardado es un atajo que se concilia cada noche (CTB-07). | V2 | — |
| T-09 | Auditoría con referencia al id del usuario, no solo su nombre. | V2 | — |
| T-12 | Caja por punto de venta si hay más de uno (P-01). | V3 | — |

Requerimientos no funcionales, todos para la V1:

- **NF-01** Respaldo diario automático de la base, con una restauración probada antes de salir.
- **NF-02** HTTPS obligatorio y expiración de sesión configurable. Admin está en internet en un dominio propio por Cloudflare Tunnel, sin puertos abiertos en el VPS, con límite de ritmo en el login y una política de contenido (CSP) que solo admite el propio sitio y Google Fonts.
- **NF-03** Pruebas automáticas de las reglas de dinero (ventas, anulaciones, cierres, pagos de pedidos, deudas) antes de cada despliegue.
- **NF-04** El POS registra una venta en menos de 2 segundos con todo el catálogo. Medido en local: la venta responde en 20–50 ms y el catálogo activo (590 KB, 60 KB comprimido desde la cuarta revisión) en 35–70 ms.
- **NF-05** Servidor de producción en un VPS en la nube (P-22), con HTTPS y respaldo diario guardado fuera del VPS.
- **NF-06** Despliegue continuo: un tag de versión que pasa las pruebas automáticas se despliega solo en el VPS, sin abrirle puertos, y si falla vuelve solo a la versión anterior.
- **NF-07** En todo campo numérico, la tecla coma escribe un punto y el punto es siempre el separador decimal; al escribir no se pone separador de miles. Un número pegado con coma se rechaza con un mensaje.
- **NF-08** Las fotos, de productos y de facturas, se respaldan cada día, cifradas y fuera del VPS, sin la limpieza de 60 días de los respaldos de la base, y la prueba semanal de restauración también las comprueba.
- **NF-09** Mientras lo escrito en un campo numérico todavía no es un número, el sistema no reescribe el campo. Un separador al comienzo vale como `0.`: `,50` y `.50` son 0,50.
- **NF-10** Si una pantalla no se puede cargar, en la app o en el navegador, el sistema lo avisa y ofrece actualizar. La persona sigue en la pantalla en que estaba, con lo que haya escrito.

## 5. Preguntas

Cada respuesta se convierte en requerimientos de la sección 3; el detalle de cómo se aplicó está en la spec del módulo.

### 5.1 Pendientes

| ID | Pregunta | Supuesto mientras tanto | Se necesita antes de |
| --- | --- | --- | --- |
| P-13 | ¿Otros métodos de pago (tarjeta, transferencia)? | Solo efectivo y QR. | Trabajo aparte, después de la V2 |
| P-33 | ¿Qué variantes hay (sabor, tamaño) y comparten costo y precio? | Cada variante sigue siendo un producto aparte, con su propio stock. | Después de la V2 (CAT-09) |
| P-01 | ¿Habrá más tiendas, depósitos o cajas? | Una tienda, una caja. | V3 |
| P-10 | ¿Hay que emitir factura (SIN) o solo nota de venta? | Solo nota de venta. | V3 |
| P-12 | ¿Se vende a crédito a clientes registrados (además de la tienda amiga)? | No. | V3 |

### 5.2 Respondidas

| ID | Pregunta | Respuesta |
| --- | --- | --- |
| P-02 | ¿Cuántos productos hay? | 880 filas en la hoja Productos (se estimaban ~1.200). |
| P-03 | ¿Se vende por peso? | Sí: V1 (CAT-08, POS-10). |
| P-04 | ¿Hay variantes? | Sí; se agrupan después de la V2 (CAT-09). |
| P-05 | ¿Se controla lote o vencimiento? | No. |
| P-06 | ¿Se permite vender sin stock? | Sí, con aviso y confirmación en la caja; el producto queda por revisar (INV-10). |
| P-07 | ¿Costo por último precio de compra o costo promedio? | Promedio ponderado desde la V2; el último costo sigue para el precio sugerido (INV-06). |
| P-09 | ¿Devoluciones de clientes después de cerrar la caja? | Sí, sin buscar la venta y en efectivo de la caja abierta (INV-13). |
| P-11 | ¿Lector de código de barras o impresora de tickets? | Lector USB sí, antes de la V2 (CAT-10, POS-15). Ticket en un trabajo aparte, después de la V2 (POS-16). |
| P-14 | ¿El POS debe funcionar sin internet? | No. |
| P-15 | ¿Qué roles hay? | Operador y Administrador (tabla 2.2). |
| P-16 | ¿Se migran datos? | Sí: productos, saldos y todos los datos de las dos planillas desde su primer registro (FIN-11). |
| P-17 | ¿Se reescribe o se trabaja sobre el proyecto actual? | Sobre el actual, con el mismo stack, previa revisión del código (T-00). |
| P-18 | ¿La tienda amiga paga en el momento? | A veces queda debiendo: cuentas por cobrar en la V1 (DEU-05 a DEU-07). |
| P-19 | ¿El operador registra consumos, ventas al costo y otros gastos de caja? | Sí, los tres. |
| P-20 | ¿A quién se le debe hoy? | A nadie, salvo lo vendido de Mami y no pagado (POS-13). |
| P-21 | ¿Cómo se paga la consignación? | Queda por pagar hasta que se registre el pago. La mercadería es de Akhana desde que llega (INV-15). |
| P-22 | ¿Dónde se aloja el sistema? | En un VPS Contabo (US East) con Ubuntu, publicado en internet en un dominio propio por Cloudflare Tunnel (sin puertos abiertos; el dominio cuesta unos US$ 11 al año); Tailscale queda solo para entrar al servidor por SSH. Respaldo diario cifrado en Backblaze B2 (`deploy.md`). |
| P-23 | ¿Se migran ventas históricas? | Sí, todas (FIN-11). |
| P-24 | ¿Cómo se trata el envío de un pedido? | Gasto de Transporte aparte, vinculado a su pedido. Desde la V2, su costo se reparte en el de los productos que llegaron (INV-07). |
| P-25 | ¿El operador puede crear productos? | Sí. |
| P-26 | Cuando una persona paga un pedido por el negocio, ¿qué es? | Una deuda del negocio con esa persona. |
| P-27 | ¿Cómo se valoran los consumos? | Al costo. Las salidas a la tienda amiga también, como venta separada. |
| P-28 | ¿Las notas sueltas de la planilla entran en la V1? | No; se ignoran al migrar. |
| P-29 | Si cambia el costo en una compra, ¿quién aprueba el precio sugerido? | Quien registra la compra, incluido el operador. |
| P-30 | ¿El operador puede cambiar el precio de venta desde el catálogo? | Sí. |
| P-31 | ¿Qué productos se venden por peso? | Frutos secos y Granel, con precio por kilo; se marcan en la columna «Se vende por» de la planilla. |
| P-32 | ¿Cómo se importan las ventas históricas? | Una venta histórica por día con sus líneas, costo y utilidad, sin caja ni pagos. |
| P-33 | ¿Los permisos son por acción o por pantalla? | Por pantalla, incluidas las anulaciones. |
| P-34 | ¿Con qué categoría se reportan la devolución a una persona y el cobro a la tienda amiga? | Devolución como Pedido y cobro como Venta. |
| P-35 | ¿Los consumos se valoran al costo aunque la planilla use el precio de venta? | Sí; en la fase 2 se comparan por cantidad, no por monto. |
| P-36 | ¿Se guarda quién consumió? | Sí, como texto libre opcional «Para quién». |
| P-37 | ¿El almuerzo es un consumo? | No: es un gasto de caja Comida. |
| P-38 | ¿Los encargos de la tienda amiga (Tía Neida) son pedido + venta al costo a crédito + cobro? | Sí, los tres pasos. |
| P-39 | ¿La venta al costo es para cualquiera y regalos y roturas son consumos? | Venta al costo para cualquiera, con comentario; crédito solo a un cliente registrado. Regalos y roturas son ventas al costo, no consumos. |
| P-40 | ¿Cómo se migra la hoja Consumos, que se superpone con los gastos Consumo de Transacc.? | Se corrigió la planilla para que cada consumo quede solo en Consumos, con código y costo (`migration.md`). |
| P-41 | ¿Se migra HOJITA? | No; lo pendiente se pasó a las otras hojas. |
| P-42 | ¿Qué pasa con ventas antiguas de productos que no están en Productos? | Son filas de Ventas sin código: se identificaron en la planilla; las de Mami son de tercero y el resto, sin identificar definitivo (`migration.md`). |
| P-43 | ¿Cómo se migran los pagos de pedidos sin contarlos dos veces con Transacc.? | Transacc. es la única fuente de dinero; los pagos históricos entran sin movimiento, solo para el estado de pago. Se compararon por mes antes de importar. |
| P-44 | ¿Qué descuentos y asignaciones admiten las líneas libres? | Sin descuento por unidad; descuento general repartido solo entre las líneas normales; asignación solo a productos por unidad; tipo y dueña fijos. |
| P-45 | ¿Cómo se migran los pedidos 1 a 341, sin líneas? | Solo con la cabecera. |
| P-46 | ¿De dónde sale el proveedor de los pedidos? | De una columna nueva Proveedor en la planilla, confirmada por el dueño. |
| P-47 | ¿Cómo se migran los pedidos «A Cuenta» sin monto pagado? | Con la columna nueva Monto pagado; el resto queda por pagar. |
| P-48 | ¿Qué concepto se propone al devolverle a Mami? | Ya no se propone: sale de lo marcado. Las ventas van como «Pago a tercero» y los pedidos y envíos como «Pedido» (P-65). |
| P-49 | ¿Qué cliente propone el cobro de la venta al costo? | «Sin cliente»; al dar crédito se propone el único cliente activo. |
| P-50 | ¿Los productos especiales llevan categoría y proveedor? | Sí, reales (los de Mami: Inciensos y Sagrada Madre). |
| P-51 | ¿Cómo se corrige un pedido cuando llega algo distinto de lo pedido? | Se edita con motivo: lo no pedido es una línea nueva, lo que falta se quita, el total no baja de lo pagado y el envío se rehace con alerta (COM-11, COM-12). |
| P-52 | ¿Para qué día cuentan lo cargado pasada la medianoche y el cierre del día siguiente, y qué pasa con lo ya registrado? | Para el día de operación de su caja, el elegido al abrirla (CAJ-12); lo ya registrado conserva su día, salvo las cajas #146, #147 y #148, que pasan una sola vez al 28, 29 y 30/10. No hay forma de cambiar el día de una caja (CAJ-11). |
| P-53 | ¿Se hacen las dos semanas en paralelo con las planillas antes de dejarlas? | No; la tienda usa solo el sistema. |
| P-54 | ¿Cuántas fotos por producto? | Una; las presentaciones comparten la del producto (CAT-11, CAT-12). |
| P-55 | ¿Dónde se guardan las fotos? | En un volumen del VPS, con copia cifrada en B2 (NF-08). |
| P-56 | ¿Se conserva el original de la foto? | No: hasta 1600 px y una miniatura, sin metadatos. |
| P-57 | ¿Cómo verá la web las fotos? | Se decide en un trabajo de Akhana Web; aquí no se abre nada a internet. |
| P-58 | ¿Los productos por kilo y las presentaciones llevan código de barras? | El producto por kilo no; desde la V2, sus empaques sí (CAT-15). |
| P-59 | ¿Se asigna un código desconocido desde la caja? | No: la caja solo avisa, y se carga desde Productos. |
| P-60 | ¿Qué IA lee los pedidos? | OpenAI con `gpt-6.1-terra`, sin que entrene con los datos; los nombres en fotos y textos pueden salir. Lo leído siempre es un borrador. |
| P-61 | ¿Cómo entran el texto y la foto? | Texto al pedir: pedido pendiente con costos del sistema. Foto al llegar: precios reales. Foto sin pedido: pedido entregado. Un proveedor por mensaje. |
| P-62 | ¿Qué propone con datos dudosos? | Cantidad «4 a 5»: el menor; sin número: 1, ambas resaltadas. «Cancelado»: el pago, con origen vacío. Costo desconocido: en blanco, con el cálculo en un mensaje. |
| P-63 | ¿Y si el mensaje no usa las palabras del catálogo? | Se sugieren los productos con más palabras en común, sin elegir ninguno; la medición con 5 textos reales dio 75 % con el buscador solo. |
| P-64 | ¿Cómo se cobra un peso que no es presentación? | En «Otro peso», el peso se escribe en kg o g solo en la venta y el total se puede subir o bajar; al cambiar el peso se vuelve a calcular. Reemplaza al descuento por kilo. No aplica a presentaciones, líneas libres ni venta al costo. |
| P-65 | ¿Cómo se le paga a Mami y se sabe qué le falta? | Marcando las deudas que se pagan; cada una se paga completa y no hay monto libre. Si se marcan ventas y pedidos, quedan dos registros: Pago a tercero y Pedido. Anular un pago, un envío, un pedido o una venta ya pagados se rechaza hasta anular su devolución. |
| P-66 | ¿Qué pagaron las devoluciones hechas antes de poder marcar? | Las deudas más antiguas de su concepto y, si sobra, las más antiguas de cualquier tipo; en producción calzaron exacto (`debts.md`). |
| P-67 | ¿Los productos de terceros (Mami) llevan stock? | No (CAT-05). |
| P-68 | ¿Para quién es la contabilidad y en qué régimen está Akhana? | Para decidir, exportable para un contador. Akhana está en el Régimen Tributario Simplificado: su cuota es un gasto, Impuestos (FIN-05, CTB). |
| P-69 | ¿Los retiros de los socios son utilidad? | No: todo pago por trabajo, de un socio o no, es sueldo. «Utilidad (retiro del dueño)» pasa a llamarse Sueldos y hay un solo patrimonio (FIN-05, CTB-04). |
| P-70 | ¿Cómo se valora lo que bonifica el proveedor? | A costo 0, y baja el promedio; el precio sugerido usa lo pagado (INV-22). |
| P-71 | ¿Se vende a veces el empaque entero? | Sí: un empaque puede marcarse «se vende», con precio propio (CAT-15). |

## 6. Hoja de ruta

Las planillas ya se dejaron: la tienda registra todo solo en el sistema, sin periodo en paralelo (P-53); el inventario (V2) y las extensiones (V3) llegan después sin frenar la operación. Ninguna fase avanza sin pasar su compuerta, probada con datos reales de la tienda.

1. ✅ **Fase 0 · Decisiones y base técnica** — Revisión del código, Flyway, secretos, roles (T-00 a T-19, USR-05).
   - Compuerta pendiente: servidor de producción listo (NF-01, NF-02, NF-05).
2. 🟡 **Fase 1 · V1** — Compras, deudas, consumos, venta por peso, caja, historial, reportes, importación y migración. Construida.
   - Compuerta: productos, saldos y todo el historial de las dos planillas migrados en producción.
3. ❌ **Fase 2 · Dos semanas en paralelo con las planillas** — Cancelada por decisión de Joaquín: la tienda usa solo el sistema (P-53).
4. **Fase 3 · V2: inventario** — INV-01 a INV-22, CAT-05, CAT-14, CAT-15, CON-04, COM-10, COM-28, COM-29, T-04. En
   cuatro trabajos, uno detrás de otro: empaques, núcleo, bonificaciones y devoluciones, y reposición y análisis.
   - Publicación: la V2 sale entera, una sola vez, con la Fase 4; entre trabajos no se publica nada.
   - Compuerta: todos los productos contados (INV-18) y un conteo físico completo cuadra con el sistema.
5. **Fase 4 · V2: contabilidad** — CTB-01 a CTB-12 y las categorías nuevas de FIN-05. Arranca el mes siguiente al conteo completo (CTB-05).
   - Compuerta: un mes cerrado cuadra con Finanzas y con el kardex (CTB-07).
6. **Fase 5 · V3: extensiones** — Facturación (P-10), clientes y crédito (P-12), varias tiendas o cajas (P-01), reportes avanzados. En trabajos aparte, después de la V2: ticket (POS-16), otros medios de pago (P-13) y variantes (CAT-09, P-33).

### Próximos pasos

Solo los pasos abiertos; al terminar uno se borra de aquí (queda en git).

- [ ] COM-10: publicada la V2 y antes de empezar el conteo (INV-18), revisar «Cajas a empaques» en Productos con el catálogo de producción y confirmar o descartar cada caja.
- [ ] INV-04, INV-19: publicada la V2 y con los primeros conteos, revisar con datos reales el mínimo sugerido y la primera lista de Para pedir de cada proveedor.
- [ ] COM-20: para encenderlo, dejar `OPENAI_API_KEY` en el `.env` del VPS y reiniciar; a los 30 días, mirar la métrica de `purchases.md`, incluido el tiempo.
- [ ] Salir a internet (NF-02, `deploy.md` «Paso a internet»): publicada la versión, cada administrador activa su 2FA y todos cambian la contraseña por la dirección de Tailscale; Joaquín compra el dominio, crea el túnel y pone el token; la caja y los teléfonos pasan a `admin.<dominio>`; Joaquín apaga `tailscale serve` y saca de Tailscale los equipos de la tienda.
- [ ] Al publicar el 2FA para todos (USR-08): antes de su turno, cada operador instala una app autenticadora y activa el 2FA con el QR en su primer ingreso.
- [ ] Después de migrar: registrar el pago de `PED-H00487` (Savia Herbolarita, Bs 122) hecho por Mami (DEU-02).
- [ ] Conciliaciones con el banco (nov-dic y 07-09/12, aplicadas a mano en producción): contar Efectivo (debería dar Bs 23.348,21 más lo movido después) y cargar desde Anticipo Mami lo que rinda Mami: 35 del PED-000104 y 394 del PED-000113, quedan 5.710 (`migration.md`).
- [ ] CAJ-11: cerrar las cajas #146, #147 y #148 antes de desplegar; al día siguiente, comparar ventas por día del 28, 29 y 30/10 con el Total del día de la planilla (`cash.md`).

### Cómo se trabaja cada módulo

1. Revisar en este archivo los requerimientos y preguntas del módulo.
2. Escribir `specs/<modulo>.md` con los requerimientos del módulo como escenarios (cuando / entonces), usando los mismos IDs, y una lista de tareas al final.
3. Validar los escenarios con casos reales de la planilla.
4. Construir con pruebas: las reglas de dinero tienen pruebas automáticas antes de dar el módulo por terminado.
5. Probar con datos reales; lo que falle se agrega aquí como requerimiento nuevo.
6. Al cerrar: actualizar la fila del tablero y borrar el paso hecho de «Próximos pasos». El detalle va a la spec del módulo, no aquí.
