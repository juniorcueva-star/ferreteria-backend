# Decisiones tomadas

Registro de las decisiones de diseno tomadas durante el desarrollo (que se decidio y por que).

## Generales

- **D01. CLAUDE.md no existia.** Se creo desde cero con la descripcion del proyecto, los comandos y la
  seccion ESTANDARES DE CALIDAD pedida.
- **D02. El paso 5 estaba incompleto.** Solo estaba hecho el 5.1 (empresa, ubicacion, usuario). Antes del
  paso 6 se completaron el 5.2 (catalogo e inventario) y el 5.3 (operaciones), porque todos los pasos
  siguientes dependen de esas entidades.
- **D03. Pruebas contra PostgreSQL real en un esquema aparte.** Las pruebas usan el perfil `test`
  (`src/test/resources/application-test.yml`), que se conecta a la misma base de `.env` pero en el esquema
  `pruebas` (`?currentSchema=pruebas`). Flyway crea ese esquema y aplica V1, V2... la primera vez. Asi no
  hace falta crear otra base de datos en la laptop, no se tocan los datos de desarrollo y se prueban los CHECK
  e indices parciales que H2 no soporta.

## Entidades (paso 5)

- **D04. Fechas con `@CreationTimestamp`.** Columnas como `venta.fecha`, `pago.fecha` o `traslado.fecha_envio`
  tienen `DEFAULT NOW()` en la BD, pero JPA inserta todas las columnas; por eso Hibernate pone la fecha al insertar.
- **D05. Llaves foraneas compuestas.** Las FK compuestas de V1 (por ejemplo, la presentacion debe ser del mismo
  producto) se mapean como `@ManyToOne` simples; la BD sigue validando la combinacion y el service tambien lo comprueba.
- **D06. `TipoMovimiento` sabe si es entrada o salida**, replicando el CHECK `ck_mov_signo`, para que el codigo
  no tenga que repetir esa lista.

## Errores, DTOs y validaciones (paso 6)

- **D07. Formato unico de error** `ErrorResponse(codigo, mensaje, detalle, fecha)`. `detalle` es una lista de
  textos (vacia si no hay nada que agregar); en errores de validacion trae una linea por campo
  (`"cantidad: debe ser mayor que 0"`). Se eligio lista para que el frontend no tenga que adivinar el tipo.
- **D08. Codigos de error y estados HTTP** (enum `CodigoError`): 400 `VALIDACION`/`SOLICITUD_INVALIDA`,
  401 `NO_AUTENTICADO`/`CREDENCIALES_INVALIDAS`, 403 `ACCESO_DENEGADO`, 404 `RECURSO_NO_ENCONTRADO`,
  409 `DUPLICADO`/`STOCK_INSUFICIENTE`/`CONFLICTO_DATOS`, 422 `REGLA_NEGOCIO` (la peticion esta bien formada
  pero el negocio no la permite, Ej: vender sin caja abierta), 500 `ERROR_INTERNO`.
- **D09. Los errores de la BD no se exponen.** Si un CHECK/UNIQUE rechaza algo que el service no detecto, se
  responde 409 `CONFLICTO_DATOS` con un mensaje generico y el detalle tecnico solo va al log.
- **D10. Paginacion.** Todos los listados reciben `page`, `size` y `sort` (Spring Data) y responden
  `PaginaResponse` (`contenido`, `pagina`, `tamano`, `totalElementos`, `totalPaginas`). Tamano por defecto 20 y
  maximo 100 (`spring.data.web.pageable.max-page-size`): aunque se pida `size=5000` se devuelven 100.
- **D11. DTOs como `record`** de Java: inmutables, con validaciones Bean Validation en los `...Request` y un
  metodo estatico `desde(entidad)` en los `...Response` para convertir dentro del service.

## Seguridad (paso 7)

- **D12. JWT con el "resource server" de Spring Security** (HS256, `NimbusJwtEncoder`/`NimbusJwtDecoder`) en vez
  de un filtro escrito a mano: Spring valida firma y vencimiento, y se escribe menos codigo propio que pueda fallar.
  La clave viene de `JWT_SECRET` (minimo 32 caracteres; si falta, la app no arranca). El token dura 8 horas
  (`JWT_EXPIRACION_MINUTOS`), un turno de trabajo.
- **D13. El usuario se lee de la BD en cada peticion** (`UsuarioJwtConverter`). El token solo sirve para
  identificarlo; rol y tienda se toman de la BD. Asi un usuario desactivado pierde el acceso al instante y un
  cambio de tienda aplica sin esperar a que venza el token. Costo: una consulta por id (clave primaria) por peticion.
- **D14. Permisos por rol con `@PreAuthorize`** en cada controller y **permisos por tienda en los services**
  (`AccesoUbicacionService`): el ADMIN ve y opera todo; VENDEDOR y ALMACENERO solo su propia ubicacion. Si piden
  datos de otra ubicacion se responde 403; si no indican ubicacion se usa la suya.
- **D15. Roles y ubicaciones:** VENDEDOR solo puede asignarse a una TIENDA y ALMACENERO a un ALMACEN; el ADMIN no
  tiene ubicacion. No se puede quitar el ultimo ADMIN activo ni un ADMIN puede desactivarse a si mismo.
- **D16. Admin inicial:** al arrancar, si no hay ningun ADMIN activo se crea uno con `ADMIN_USERNAME` y
  `ADMIN_PASSWORD`. Si `ADMIN_PASSWORD` no esta configurada solo se registra una advertencia (no hay contrasenas
  en el codigo).
- **D17. Login sin pistas:** usuario inexistente, contrasena incorrecta o usuario inactivo dan el mismo 401
  `CREDENCIALES_INVALIDAS`, y cuando el usuario no existe igual se calcula un BCrypt para que el tiempo de respuesta
  no revele que usuarios existen.
- **D18. Empresas, ubicaciones y usuarios** se administran por API (solo ADMIN). Las ubicaciones las puede listar
  cualquier usuario autenticado: su nombre no es un dato sensible y se necesita, por ejemplo, para ver el destino
  de un traslado. No se borran registros: se desactivan (`activo=false`) para no romper el historial.
- **D19. CORS** configurable con `CORS_ORIGENES` (por defecto los puertos tipicos de Vite y React en localhost).

## Catalogo (paso 8)

- **D20. Producto y presentaciones se crean juntos.** Un producto nace con al menos una presentacion; si ninguna
  se marca como principal, la primera lo es. Siempre hay exactamente una principal y activa: para cambiarla se
  marca otra como principal (la anterior se desmarca sola). Antes de marcar la nueva se guarda el cambio de la
  anterior, porque el indice unico parcial `uq_presentacion_principal` no permite dos principales ni por un instante.
- **D21. La unidad base no se puede cambiar** despues de crear el producto: el stock y el kardex ya estan
  guardados en esa unidad.
- **D22. Productos por UNIDAD solo aceptan factores enteros** (no existe "media unidad" de un perno); los productos
  por KILO o METRO si aceptan fracciones (medio kilo = 0.5).
- **D23. Fotos con almacenamiento intercambiable** (`AlmacenImagenes`): si existe `CLOUDINARY_URL` se usa
  Cloudinary; si no, se guardan en la carpeta `./imagenes` (`IMAGENES_DIRECTORIO`) y se publican en `/imagenes/**`.
  Asi el sistema funciona sin cuenta de Cloudinary. El tipo de archivo se reconoce por sus primeros bytes (no por el
  Content-Type que manda el cliente), se aceptan JPG, PNG y WEBP de hasta 2 MB y el nombre del archivo lo genera
  el sistema (UUID), para que nadie pueda escribir en otra ruta.
- **D24. Nada se borra.** Productos, presentaciones y categorias se desactivan (`activo=false`) porque las ventas,
  compras y el kardex los referencian.
- **D25. Listado de productos con presentaciones** usando `@BatchSize` en la relacion: las presentaciones de toda
  la pagina se cargan en una sola consulta extra (evita el problema N+1 sin paginar en memoria).

## Compras y movimiento de stock (paso 9)

- **D26. Un solo punto modifica el stock: `MovimientoStockService`.** Bloquea la fila con `SELECT ... FOR UPDATE`
  (bloqueo pesimista), valida que no quede negativa, actualiza y escribe el kardex con el saldo resultante. Exige una
  transaccion abierta (`Propagation.MANDATORY`): si algo falla despues, se deshace todo junto (stock, kardex y documento).
- **D27. Orden fijo de bloqueo.** Si una operacion mueve varios productos, las filas se bloquean ordenadas por id de
  producto. Dos ventas con los mismos productos en distinto orden no pueden bloquearse mutuamente (deadlock).
  Si un producto aparece en varias lineas se suma en un solo movimiento.
- **D28. Fila de stock creada con `INSERT ... ON CONFLICT DO NOTHING`.** La primera entrada de un producto en una
  ubicacion crea su fila en 0 y luego la bloquea; si dos transacciones la crean a la vez no hay error de duplicado.
- **D29. Precio de compra por presentacion.** En la compra se ingresa la cantidad y el precio tal como vienen en el
  comprobante (Ej: 2 cajas de 25 kg a S/ 100). El sistema calcula la cantidad base (50 kg), el subtotal (S/ 200) y el
  costo por unidad base (S/ 4.0000), que se guarda en el detalle y en el kardex.
- **D30. IGV de compras.** Los precios se ingresan con IGV. Con FACTURA se separa base e IGV (credito fiscal); con
  boleta, nota de venta o sin comprobante el IGV no es deducible y todo queda como subtotal (IGV 0).
- **D31. Comprobante duplicado.** No se puede registrar dos veces el mismo `serieNumero` del mismo proveedor mientras
  la compra este REGISTRADA (comparacion sin importar mayusculas).
- **D32. Anulacion de compra (solo ADMIN, con motivo).** Retira del stock lo que entro (kardex `ANULACION_COMPRA` con
  el motivo) y agrega "ANULADA: motivo" a la observacion (no hay columna de motivo en V1 y no hacia falta una
  migracion). Si esa mercaderia ya se vendio o traslado y no alcanza el stock, la anulacion se rechaza con
  `STOCK_INSUFICIENTE`: primero hay que corregir con un ajuste.
- **D33. Quien compra:** ADMIN (indicando la ubicacion) y ALMACENERO (solo en su almacen). El ADMIN puede comprar
  directo a una tienda.

## Inventario y traslados (paso 10)

- **D34. Migracion V3: secuencia `traslado_codigo_seq`.** El codigo `TR-000001` debe existir al insertar el
  traslado (columna NOT NULL UNIQUE). Una secuencia de PostgreSQL da numeros unicos aun con envios simultaneos, sin
  tablas extra ni doble escritura. Es la unica migracion nueva; V1 y V2 no se tocaron.
- **D35. Traslado en dos pasos.** Enviar resta del origen; recibir suma en el destino. Mientras esta ENVIADO la
  mercaderia esta "en camino" y no se puede vender en ninguna de las dos ubicaciones. Solo un traslado ENVIADO se
  puede anular (devuelve al origen); uno RECIBIDO ya no, se corrige con otro traslado o un ajuste.
- **D36. Quien hace que en traslados:** enviar y anular, ADMIN o ALMACENERO desde su almacen; recibir, quien trabaja
  en la ubicacion destino (el vendedor de esa tienda) o el ADMIN. No hay recepcion parcial: si llega menos, se recibe
  y se registra un ajuste de salida con el motivo.
- **D37. Ajustes de inventario** (ENTRADA/SALIDA) con motivo obligatorio, solo ADMIN o ALMACENERO en su almacen.
  Los vendedores no ajustan stock: una rotura en tienda la registra el ADMIN.
- **D38. Inventario inicial** (solo ADMIN): para cargar el stock con el que se empieza. Solo se permite si el producto
  no tiene ningun movimiento en esa ubicacion; despues se usan compras o ajustes, para que el kardex no se reescriba.
- **D39. Visibilidad del stock y kardex:** quien no es ADMIN solo ve su ubicacion (el vendedor no ve el stock del
  almacen ni de la otra tienda). Es la interpretacion mas estricta de "no ver datos de otra tienda"; si se quiere que
  el vendedor consulte el almacen se cambia en `InventarioService`.
- **D40. Fechas de los filtros** (`desde`/`hasta`) son dias de Lima: el dia va de 00:00 a 24:00 hora de Lima
  aunque el servidor este en UTC (componente `Calendario`).

## Clientes y caja (paso 11)

- **D41. Clientes compartidos.** La tabla cliente no tiene tienda: un cliente puede comprar en ambas tiendas.
  Lo que si es por tienda son sus deudas (ventas a credito), que se filtran por la tienda de la venta.
  Pueden registrarlos ADMIN y VENDEDOR. El documento se valida con las mismas reglas del CHECK `ck_cliente_doc`
  (DNI 8 digitos, RUC 11, CE obligatorio, NINGUNO sin numero) para dar un mensaje claro antes de llegar a la BD.
- **D42. Una caja abierta por usuario y solo en una tienda.** El vendedor abre en su tienda; el ADMIN puede abrir
  indicando la tienda (por ejemplo, para cubrir un turno). El indice unico parcial `uq_caja_abierta_usuario` es la
  ultima barrera si llegan dos aperturas a la vez.
- **D43. Cuadre de caja:** efectivo esperado = monto de apertura + pagos VALIDOS en efectivo de esa caja (ventas al
  contado, adelantos de fiado y abonos). Los pagos con Yape, tarjeta, etc. se informan por metodo pero no cuentan
  para el efectivo. Diferencia = contado - esperado (negativo = falta dinero).
- **D44. Cierre sin carreras:** las ventas y abonos toman un bloqueo compartido (`FOR SHARE`) de la caja y el cierre
  un bloqueo exclusivo. Si se cierra mientras se registra una venta, el cierre espera a que termine y la incluye; una
  venta que llega despues del cierre ve la caja CERRADA y se rechaza.
- **D45. Solo el duenio de la caja (o el ADMIN) la cierra.** Los vendedores pueden consultar las cajas de su tienda,
  no las de la otra.

## Ventas (paso 12)

- **D46. La venta se emite en la tienda de la caja abierta del usuario.** No se envia la tienda en el request:
  sale de la caja (y el RUC, de la tienda). Asi un vendedor no puede vender a nombre de otra tienda. Si lo
  cambiaron de tienda con la caja abierta, ya no puede cobrar en la anterior.
- **D47. Solo NOTA_VENTA en la Fase 1.** Boleta y factura electronica (SUNAT) quedan para la Fase 2.
- **D48. Correlativo por tienda** en `serie_correlativo`, con bloqueo exclusivo de la fila para que dos ventas no
  reciban el mismo numero. Si la tienda aun no tiene serie, se crea sola: `NV` + id de la tienda con 2 digitos
  (NV02...). Como el numero se toma dentro de la misma transaccion, si la venta falla (por ejemplo, sin stock) el
  numero no se consume y no quedan huecos.
- **D49. Orden de bloqueos en una venta:** caja (compartido) -> serie de la tienda (exclusivo) -> filas de stock
  (por id de producto). Siempre el mismo orden, por eso no hay deadlocks. Como las ventas de una misma tienda se
  ordenan en la serie, el bloqueo del stock protege sobre todo frente a traslados y ajustes simultaneos; las pruebas
  de concurrencia cubren ambos casos (y se comprobo que sin el bloqueo de stock la prueba de ajustes falla).
- **D50. El precio lo pone el sistema,** no el cliente: se toma de la presentacion. El vendedor solo puede aplicar
  un descuento por linea que no supere el importe de la linea. `venta.descuento` guarda la suma (informativo).
- **D51. IGV incluido:** total = suma de lineas; subtotal = total / 1.18 (redondeo HALF_UP); IGV = total - subtotal.
  Asi el CHECK `total = subtotal + igv` siempre cuadra.
- **D52. Pagos por codigo de metodo** (`"metodoPago": "EFECTIVO"`, `"YAPE"`...) en vez de id, porque son estables
  (vienen de V2) y mas legibles en Swagger. Los metodos con `requiere_referencia` exigen `numeroOperacion`.
- **D53. Contado:** los pagos deben cubrir el total. Si se paga de mas, la diferencia es vuelto y solo puede salir
  del efectivo; el pago en efectivo se guarda por el monto neto (lo que realmente queda en la caja). Pagar de mas
  con Yape o tarjeta se rechaza.
- **D54. Credito (fiado):** requiere cliente; los pagos son un adelanto opcional (pago mixto permitido) que no puede
  superar el total; el resto es `saldo_pendiente`. La fecha de vencimiento es opcional y no puede ser pasada.
- **D55. Anulacion de venta:** devuelve el stock (kardex `ANULACION_VENTA`), pone los pagos en ANULADO (salen del
  cuadre) y deja el saldo en 0. Se permite solo si todas las cajas donde se cobro siguen ABIERTAS, porque el dinero
  se devuelve desde esa caja; con la caja cerrada la devolucion de dinero sera una nota de credito (Fase 2). El
  vendedor solo anula ventas de su tienda emitidas en una caja aun abierta; el ADMIN puede anular, por ejemplo, un
  fiado sin pagos de una caja ya cerrada.

## Fiado (paso 13)

- **D56. El abono se cobra en la tienda que vendio,** en la caja abierta del usuario (puede ser otro dia y otra caja
  que la de la venta). Cada tienda tiene su RUC: el dinero de una deuda de la tienda 1 no entra a la caja de la
  tienda 2. Admite varios metodos a la vez y no puede superar el saldo pendiente.
- **D57. Bloqueo de la venta al abonar** (`FOR UPDATE`): dos abonos simultaneos a la misma deuda no pueden pagar de
  mas. Orden de bloqueo en abonos y anulaciones: venta -> caja (igual en ambos, sin deadlocks).
- **D58. Reporte de deudores** agrupado por cliente (deuda total, cantidad de ventas, deuda mas antigua y vencimiento
  mas proximo), de mayor a menor deuda, paginado y por tienda (el vendedor solo ve los deudores de su tienda).
  El orden lo fija la consulta; el parametro `sort` se ignora en este reporte.
- **D59. Abonos en el cuadre:** los abonos en efectivo suman al efectivo esperado de la caja donde se cobraron; el
  resumen de caja los muestra aparte (`totalAbonos`).

## Reportes (paso 14)

- **D60. Reportes calculados en la BD** con consultas JPQL agregadas (`group by`, `sum`, `case`) que devuelven
  directamente el DTO (`select new ...Response(...)`): no se cargan miles de ventas en memoria para sumarlas.
- **D61. Todos los reportes son paginados** (aunque "ventas por tienda" tenga pocas filas) para cumplir la regla de
  no devolver listas sin limite. El orden lo fija cada consulta (por tienda, o de mayor a menor monto).
- **D62. Rango de fechas obligatorio** (`desde` y `hasta`, dias de Lima, ambos inclusive) en los reportes de ventas,
  traslados, compras y productos. En compras se usa la fecha de emision del comprobante.
- **D63. Que cuenta cada reporte:** las ventas y productos vendidos solo consideran ventas EMITIDAS (las anuladas se
  informan aparte como `cantidadAnuladas`); compras solo REGISTRADAS; traslados por estado (recibidos, en camino,
  anulados) agrupados por tienda destino. "Productos mas vendidos" ordena por monto o por cantidad en unidad base.
- **D64. Alcance por rol:** ventas por tienda y productos mas vendidos: ADMIN y VENDEDOR (su tienda). Traslados por
  tienda y compras por proveedor: ADMIN y ALMACENERO (su almacen). Stock bajo: todos (su ubicacion).

## Swagger y pruebas (paso 15)

- **D65. Permisos por rol en una tabla por URL (reemplaza a `@PreAuthorize` de D14).** Al escribir las pruebas de
  seguridad se vio que con `@PreAuthorize` en el metodo, Spring valida el cuerpo (`@Valid`) antes de revisar el rol:
  un vendedor que mandaba un cuerpo vacio a un endpoint de ADMIN recibia 400 con el detalle de los campos en vez de
  403. Ahora todos los roles estan en `SecurityConfig.permisosPorRol`, que se evalua en el filtro antes de leer el
  cuerpo. Ventajas: un solo lugar para revisar quien puede hacer que, y cualquier ruta no listada queda cerrada
  (`denyAll`). La regla por tienda sigue en los services.
- **D66. Swagger** agrupa los endpoints por modulo (numerados en orden de uso), recuerda el token
  (`persist-authorization`) y cada operacion documenta las respuestas de error comunes con el esquema `ErrorResponse`.
- **D67. Tipos de prueba:** unitarias con JUnit 5 y Mockito para la logica de negocio (calculos de venta, vuelto,
  cuadre de caja, abonos, movimiento de stock, permisos por tienda); de repositorio (`@DataJpaTest`) para las
  restricciones de la BD; de integracion (`@SpringBootTest` + MockMvc) para los flujos completos por HTTP con JWT
  real; y de concurrencia con hilos que arrancan a la vez. Todas corren contra PostgreSQL real.

## Datos de demostracion y prueba de punta a punta

- **D68. Datos demo en Java, solo con el perfil `dev`** (`DatosDemoConfig`), no en migraciones: asi nunca llegan a
  produccion y V1/V2 quedan intactas. Se cargan una sola vez (si ya existe "Almacen Central" no hace nada). El stock
  inicial se registra con `MovimientoStockService` como `INVENTARIO_INICIAL`, por lo que queda en el kardex. La
  contrasena de los usuarios demo viene de `DEMO_PASSWORD`; si falta, no se cargan.
- **D69. El perfil por defecto es `dev`** (`spring.profiles.default`), para que en la laptop baste con arrancar.
  Para otro entorno se define `SPRING_PROFILES_ACTIVE`.
- **D70. Fechas de negocio siempre en hora de Lima.** La prueba de punta a punta se corrio a las 23:58 de Lima (04:58
  UTC) y mostro que `@PastOrPresent` en la fecha de compra usaba la zona del servidor. Ahora esa regla se valida con el
  componente `Calendario` (dia de Lima), igual que los reportes y el vencimiento del fiado, y las pruebas usan la
  fecha de Lima.

## Revision final (hallazgos corregidos)

- **D71. Contrasenas de hasta 72 bytes.** BCrypt solo admite 72 bytes: una contrasena de 40 "ñ" (80 bytes) daba
  error 500 al crear el usuario. La anotacion `@Contrasena` valida 8 a 72 caracteres y como maximo 72 bytes (400).
- **D72. Lista blanca de ordenamiento** (`Ordenamiento.validar`): cada listado acepta `sort` solo por ciertos campos.
  Antes se podia ordenar por `passwordHash` o por una coleccion (`detalles.subtotal`), lo que repetia filas.
- **D73. Cantidades hasta 1 000 000 por linea** y los valores que no caben en la columna (SQLState 22xxx) responden
  400 "Algun valor excede el rango permitido" en vez de un 409 con un mensaje que no correspondia.
- **D74. Tamano de pagina por defecto 20 en todos los listados** (`@PageableDefault` usaba 10 sin indicarlo).
- **D75. Fotos: borrado despues de confirmar.** Al reemplazar la foto, la anterior se borra solo si la transaccion se
  confirma; si se deshace, se borra la recien subida. Nunca queda un producto apuntando a un archivo borrado.
- **D76. Una tienda solo recibe compras con su propio RUC.** El almacen, compartido, recibe compras de ambas empresas.
- **D77. Rutas no listadas cerradas:** una ruta que no esta en la tabla de permisos responde 403 a un usuario
  autenticado (y 401 sin token), en vez de 404. Es mas seguro: no revela que rutas existen.

## Frontend web (repositorio ferreteria-frontend)

- **D78. Filtro `productoIds` en `GET /api/inventario/stock`.** La pantalla de Productos del frontend muestra una
  columna de stock por cada ubicacion para los productos de la pagina. Sin este filtro habia que pedir el stock
  producto por producto (20 peticiones por pagina). Ahora se pide en una sola consulta
  (`?productoIds=1,2,3&size=100`). Es un cambio minimo: un parametro opcional, sin cambios de esquema; respeta la
  regla por tienda (el vendedor sigue viendo solo su ubicacion) y acepta como maximo 100 productos (422 si se pasa).
  Prueba: `InventarioIntegrationTest.stockDeVariosProductos`.

## Segunda fase (rama catalogo-busqueda)

- **D79. Categorias de ferreteria en V9** (Pernos, Tuercas, Remaches pop, Autoroscantes, Tornillos, Tirafones,
  Brocas, Bridas), escritas como las de V2 (primera letra en mayuscula). No se borra ninguna de V2 y se omite una si
  ya existe con el mismo nombre sin importar mayusculas, porque el nombre de categoria es unico.
- **D80. Decimales y factor sugerido en `unidad_medida` (V9).** El formulario de presentaciones necesita mostrar
  cuantos decimales acepta cada unidad (docena 0, kilo 3) y proponer el factor (docena 12, ciento 100). La
  presentacion no se enlaza a la unidad: copia nombre, factor y decimales al crearse y luego se pueden editar
  (`decimales` es opcional en el request; si falta, 0 para productos por UNIDAD y 3 para KILO o METRO).
- **D81. Regla de decimales (D8) en ventas y compras** (`ReglaDecimales`). Si la cantidad tiene mas decimales de los
  que acepta la presentacion responde 422 ("La presentacion Docena de ... no acepta fracciones"). En una compra sin
  presentacion se usa la regla de la unidad base. Cotizaciones y encargos la aplican cuando se construyan (B4 y B5).
  Cambio de comportamiento: antes se podia vender 0.5 Ciento; ahora se usa la presentacion Medio ciento o Unidad.
- **D82. Marca por defecto VARIADO** tambien en el backend: un producto creado o actualizado sin marca queda como
  VARIADO, igual que en el sistema actual del cliente. Los productos ya existentes no se modifican.
- **D83. Acciones en lote** (`POST /api/productos/acciones-lote`, solo ADMIN): asignar categoria, activar o
  desactivar de 1 a 200 productos. Todo o nada: si algun id no existe responde 422 con los ids faltantes y no cambia
  ninguno. Los ids repetidos cuentan una sola vez.
- **D84. Precio sugerido (V10, reglas D9 y D10).** Cada presentacion guarda costo de referencia, porcentaje de
  ganancia, monto adicional y precio sugerido. Al registrar una compra, el costo de todas las presentaciones del
  producto pasa a ser el costo por unidad base de esa compra x el factor (si el producto viene en varias lineas, vale
  la ultima) y se recalcula el sugerido. Anular la compra no restaura el costo anterior. El precio de venta nunca
  cambia solo. La migracion completa el costo inicial con la ultima compra registrada de cada producto.
- **D85. Costo e historial solo para el ADMIN.** `GET .../precio-sugerido` e `.../historial-precios` estan
  restringidos al ADMIN en la tabla de permisos: el vendedor no debe ver el margen. Por eso el costo no se agrega a
  `PresentacionResponse`, que ven todos. `precio-sugerido` acepta `porcentajeGanancia` y `montoAdicional` opcionales
  para una vista previa sin guardar.
- **D86. Historial de precios** (`historial_precio_presentacion`, adaptada de la V4 de mejoras sin sus cambios en
  `venta_detalle`): una fila por cada cambio real del precio final (precio anterior, nuevo, usuario y fecha). Guardar
  el mismo precio no agrega fila. Si cambia el factor de una presentacion, su costo de referencia se escala.
- **D87. Disponibilidad en todas las ubicaciones** (`GET /api/inventario/resumen`, punto 1). Cualquier usuario
  autenticado puede leer el stock de todas las tiendas y el almacen activos, con su total, para atender pedidos
  grandes. Es solo lectura: no cambia `GET /api/inventario/stock` (cada uno ve el detalle de su ubicacion) ni quien
  vende, traslada o ajusta. Son tres consultas fijas (pagina de productos, ubicaciones activas y una consulta
  agregada del stock de esos productos), nunca una por ubicacion. Los productos sin stock aparecen con 0. Orden: las
  tiendas primero y despues el almacen. La busqueda por palabras se movio a `BusquedaProductos` para usarla aqui y en
  el catalogo.
- **D88. Indice de busqueda en los datos de demostracion.** Al probar la disponibilidad se vio que los productos demo
  se cargaban sin `termino_busqueda` (la V8 solo completa los productos que ya existian al migrar), asi que en una base
  nueva, como la de la nube, no aparecian al buscar por palabras. Ahora el cargador demo lo calcula.
- **D89. Encargos (V11, reglas D6 y D7).** Tabla `encargo` de un solo producto por encargo, con codigo EN-000001
  (secuencia, igual que traslados) y `observacion` (para el formulario del frontend). Crear o anular no toca el stock.
  Al entregar se crea una venta normal (contado o credito, con pagos y cliente; si no se indica cliente se usa el del
  encargo) en la caja abierta de quien entrega, que debe estar en la tienda del encargo. Si no hay stock suficiente
  responde 422 (no 409) con lo disponible y no cambia nada. Un encargo entregado o anulado no se vuelve a entregar ni
  anular. El costo puede venir en el request (lo que cuesta conseguirlo fuera); si no, se usa el costo de referencia
  de la presentacion. El precio no puede ser menor que el costo (422 y CHECK en la BD). El recargo se calcula frente al
  precio de lista y es solo informativo.
- **D90. Venta con precio acordado.** `VentaService.registrarConPrecios` permite que un documento ya acordado
  (encargo o cotizacion) fije el precio de sus lineas. El endpoint `POST /api/ventas` sigue usando siempre el precio de
  lista: el vendedor no puede cambiar precios en una venta normal.
- **D91. Cotizaciones (V12, adaptadas de V5 y V6 de mejoras).** Codigo COT-000001 por secuencia, cliente opcional,
  fecha de validez (7 dias por defecto, hasta 90) y precio editable por linea (si se omite, el de lista). Una
  presentacion por cotizacion (se suma la cantidad). Estados: BORRADOR (editable), EMITIDA (al emitirla o al
  enviarla por correo o WhatsApp) y ANULADA. La venta creada al convertir se guarda en `cotizacion.venta_id` (UNIQUE),
  sin tocar la tabla venta. Una cotizacion convertida no se anula (CHECK) ni se convierte otra vez.
- **D92. Convertir en nota de venta (D2).** Usa `registrarConPrecios` con los precios y descuentos de la cotizacion,
  asi el total es identico; descuenta stock, respeta decimales y exige caja abierta en la tienda de la cotizacion.
  Sin stock responde 409 `STOCK_INSUFICIENTE`, como cualquier venta. No se bloquea por estar vencida: el precio quedo
  acordado en el documento.
- **D93. PDF con OpenPDF 3.0.5** (licencia doble LGPL 2.1 / MPL 2.0, compatible con un proyecto propio que la usa
  como libreria sin modificarla). `GET /api/cotizaciones/{id}/pdf` se muestra en el navegador para imprimir y con
  `descargar=true` se descarga. Lleva empresa (RUC y razon social), tienda, cliente, detalle, operacion gravada, IGV
  y total, con tildes (texto para el cliente).
- **D94. Enlace publico del PDF para WhatsApp (D3).** Como la demo sera en la nube, el mensaje incluye un enlace de
  descarga sin login: `/api/publico/cotizaciones/{token}/pdf`. El token son 32 bytes aleatorios (SecureRandom) en
  Base64 URL, imposible de adivinar; una cotizacion anulada ya no se descarga. La URL base sale de `APP_URL_PUBLICA`
  o, si falta, de la direccion con la que se llamo a la API (`server.forward-headers-strategy: framework` para que
  detras del proxy de la nube use https y el dominio publico). Telefono: celular peruano de 9 digitos (con o sin 51).
- **D95. Correo (D4) con SMTP propio** (`MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM`). El
  servidor de correo solo se crea si hay `MAIL_HOST`; sin el (o sin `MAIL_FROM`) el envio responde 422 con un
  mensaje claro. Las pruebas usan un servidor simulado: nunca se envian correos reales.
- **D96. Pantallas de cotizaciones (F5).** El PDF se pide con el token de sesion, asi que el frontend lo descarga como
  archivo; "Imprimir" abre una pestana en el clic (para que el navegador no la bloquee) y le pasa el PDF; si se
  bloquea, se descarga. WhatsApp abre el enlace del backend y ademas lo deja visible por si el navegador bloquea la
  ventana. Convertir en venta pide caja abierta en la tienda de la cotizacion, como la entrega de encargos.
- **D97. Membrete del negocio en los documentos (pedido del dueno).** V13 agrega a `empresa` el telefono, el lema y
  los datos bancarios (editables por el ADMIN en Configuracion). `MembretePdf` arma el encabezado comun (logo de
  `documentos/logo.png`, nombre comercial, lema, razon social, tienda, telefono y recuadro con RUC, tipo y numero) y
  el pie con las cuentas bancarias; lo usan la cotizacion y la nueva **nota de venta en PDF**
  (`GET /api/ventas/{id}/pdf`, mismo control de tienda que ver la venta). Colores amarillo, negro y blanco. La nota
  de venta no es boleta electronica (SUNAT queda pendiente). Los datos de demostracion usan los de la tarjeta del
  negocio para la Tienda Centro; el numero de cuenta BBVA se completo con los digitos del C.C.I. (confirmar).
- **D98. Reportes en Excel con Apache POI** (licencia Apache 2.0): `GET /api/reportes/excel/ventas` (detalle,
  resumen por tienda y productos mas vendidos; sin fechas usa el mes actual), `/excel/stock` (`soloBajo` opcional) y
  `/excel/deudores` (deudores y ventas con saldo). Reutilizan los mismos servicios que los reportes en pantalla, asi
  que respetan la seguridad por rol y por tienda. Maximo 10 000 filas por hoja. Titulos en amarillo, filtros y
  primera fila fija; montos con formato "S/ 0.00".
- **D99. Auditoria (pedido del dueno).** V14 crea la tabla `auditoria` (solo se insertan filas): fecha, usuario,
  entidad (PRODUCTO, PRECIO, STOCK, VENTA, COMPRA, USUARIO, EMPRESA), id y una descripcion legible con lo que cambio
  ("Precio de Unidad: S/ 1.50 → S/ 1.80", "Stock minimo ... 0 → 5"). `AuditoriaService.registrar` exige estar dentro
  de la transaccion del cambio (`Propagation.MANDATORY`): si el cambio falla, no queda registro. Guardar sin cambios
  no registra nada. Se registran: crear/editar productos y presentaciones, fotos, acciones en lote, cambios de
  precio, stock minimo, ajustes, inventario inicial, ventas y compras anuladas, usuarios (crear, editar, contrasena)
  y empresas. Solo el ADMIN la consulta (`GET /api/auditoria`, pantalla "Auditoria"). Las ventas, compras, traslados
  y el kardex ya guardaban su usuario; la auditoria cubre lo que no tenia rastro.
- **D100. Respaldo automatico diario con un servicio de Docker Compose.** El servicio `respaldo` (imagen
  `postgres:16-alpine`, la misma version de la base) ejecuta `scripts/respaldar.sh`: cada hora revisa si ya existe
  el respaldo del dia y, si no, lo crea con `pg_dump --format=custom` (primero en un `.parcial` que se renombra al
  terminar). Asi funciona en una laptop que no esta encendida a una hora fija y no necesita el Programador de tareas
  de Windows. Guarda 30 dias (`RESPALDO_DIAS`); los respaldos manuales (`--ahora`, con hora en el nombre) no se
  borran. `scripts/restaurar.ps1` hace un respaldo de seguridad antes de restaurar. La carpeta `respaldos/` y los
  `.dump` estan en `.gitignore` (contienen datos del negocio) y `.gitattributes` fija LF en los `.sh` para que
  funcionen en contenedores Linux aunque el repositorio se clone en Windows. Probado: respaldo, limpieza de
  respaldos viejos y restauracion en una base aparte con los mismos conteos.
- **D101. Completos (pedido del dueno).** Un producto puede tener "completos": el producto junto con otras piezas a
  precio propio (Ej: perno + tuerca + arandela, o bisagra + 6 tornillos). V15 crea `completo` y
  `completo_componente` (pieza = presentacion + cantidad por completo). Sin precio, se usa la suma de las piezas
  (precio sugerido); el ADMIN puede poner otro. No tienen stock propio: una linea de venta o cotizacion es de una
  presentacion **o** de un completo (CHECK), con factor 1 y `cantidad_base` = numero de completos; al vender se
  descuenta cada pieza (`LineasDocumento.movimientos`) y `composicion` guarda las piezas tal como eran. Se venden
  por unidades enteras. Al anular, se devuelve lo que salio segun el kardex de la venta (no la definicion actual
  del completo, que pudo cambiar). No se borran: se desactivan. `LineasDocumento` resuelve las lineas de ventas y
  cotizaciones con las mismas reglas. En "productos mas vendidos" un completo cuenta bajo su producto principal.
- **D102. Punto de venta mas rapido.** `GET /api/productos/frecuentes`: los productos en mas ventas de la tienda en
  los ultimos 30 dias (el VENDEDOR, su tienda; solo activos); el punto de venta los muestra cuando el buscador esta
  vacio. En el frontend: billetes rapidos ("Paga con: Exacto, S/ 10, 20, 50...", el siguiente multiplo de 10, 20,
  50, 100 y 200 que alcanza el total) y atajos de teclado F2 (buscar) y F9 (cobrar).
- **D103. Pedidos de reposicion (tienda -> almacen).** V16 crea `solicitud_reposicion` (SR-000001) y su detalle en
  unidad base. La tienda (VENDEDOR o ADMIN) pide; el almacen (ALMACENERO o ADMIN) lo atiende y se crea un traslado
  normal con `TrasladoService.enviar` (puede enviar menos; 0 = no se envia), o lo rechaza con motivo; la tienda lo
  anula mientras esta pendiente. El pedido no mueve stock: lo mueve el traslado, que la tienda recibe como siempre.
  El VENDEDOR solo ve los de su tienda; el ALMACENERO ve todos. `GET /sugerencias`: productos de una tienda en su
  stock minimo con cantidad sugerida = 2 x minimo - stock (enteros por unidad), sin pasar de lo que hay en los
  almacenes; se usa para pedir ("Agregar lo que esta en su stock minimo") y para el "Traslado sugerido" del almacen.
- **D104. Reportes del almacen y ubicacion fisica.** `GET /api/reportes/pedido-sugerido`: productos de una ubicacion
  (normalmente el almacen) en su stock minimo, cuanto comprar (2 x minimo - stock), ultimo proveedor, ultimo costo
  por unidad base (de la ultima compra REGISTRADA) y monto estimado. `GET /api/reportes/valor-inventario`: cantidad x
  costo de la ultima compra por producto y ubicacion, con la ultima salida (movimiento con cantidad negativa: venta,
  traslado o ajuste) y `diasSinSalida` para ver lo que no se mueve; los productos sin compras no suman al valor y se
  cuentan aparte. Ambos con Excel; solo ADMIN y ALMACENERO. V17 agrega `stock.ubicacion_fisica` ("Pasillo 3 -
  Estante B"), que el ALMACENERO edita en su almacen (`PUT /api/inventario/stock/ubicacion-fisica`).
- **D105. Validacion de datos escritos a mano (pedido del dueno).** `util/Validar` aplica en el servidor: celulares
  de 9 digitos que empiezan con 9 (clientes, proveedores y empresa, que acepta varios separados por "/"; se guardan
  sin espacios, o con formato en la empresa); nombres de personas solo con letras (clientes sin RUC, contacto del
  proveedor, usuarios); razones sociales, productos, presentaciones, tiendas, categorias y completos con al menos una
  letra; RUC de 11 digitos que empieza con 10, 15, 16, 17 o 20; carne de extranjeria de 9 a 12 letras o numeros.
  Las cantidades, precios, montos y descuentos ya rechazaban negativos (Bean Validation, 400). En el frontend, el
  campo `Entrada` filtra lo que se escribe segun `inputMode` (numeric: solo digitos; decimal: digitos y un separador;
  tel: digitos y espacios), asi no se pueden escribir letras ni el signo menos, y los formularios validan con zod
  las mismas reglas antes de enviar. Datos de demostracion ajustados (celulares y nombres validos).
- **D106. Guia de traslado y ticket de 80 mm.** `GET /api/traslados/{id}/guia`: PDF A4 con el membrete (empresa de
  la tienda destino, o del origen, o la primera activa), origen, destino, estado, productos con su ubicacion fisica en
  el origen (para alistarlos) y espacio para las firmas de quien entrega y quien recibe; lo ve quien participa en el
  traslado o el ADMIN. `GET /api/ventas/{id}/ticket`: nota de venta de 80 mm de ancho para tiquetera termica, con el
  largo segun la cantidad de lineas (logo, empresa, productos, totales, pagos y cuentas). En el frontend: "Imprimir
  guia" en el detalle del traslado y "Ticket" (ademas de A4) en el detalle de la venta y al registrarla.
- **D107. Ventas en espera y conteo de caja (solo frontend).** El vendedor pausa un carrito ("Poner en espera") y lo
  retoma luego; se guardan en el navegador por usuario (maximo 5) porque no son ventas todavia: no reservan stock ni
  tocan la caja. Al cerrar la caja, "Contar billetes y monedas" suma las denominaciones del sol (S/ 200 a S/ 0.10) y
  llena el efectivo contado; el backend sigue recibiendo solo el total.
- **D108. Inventario fisico y WhatsApp.** `POST /api/inventario/conteo` (ADMIN y ALMACENERO; este en su ubicacion):
  recibe solo los productos contados con su cantidad (>= 0), bloquea las filas de stock y por cada diferencia crea un
  AJUSTE_ENTRADA (sobrante) o AJUSTE_SALIDA (faltante) con motivo "Inventario fisico dd/MM/yyyy" (mas la observacion)
  y deja una auditoria CONTEO; responde cuantos se contaron y cuantos tenian diferencia. WhatsApp sin API de pago: el
  backend arma un enlace `https://wa.me/51<celular>?text=...` que el navegador abre (el vendedor envia el mensaje desde
  su WhatsApp). `GET /api/ventas/{id}/enlace-whatsapp`: mensaje con el total, el saldo y un enlace al PDF de la nota;
  como el cliente no inicia sesion, V18 agrega `venta.token_publico` (aleatorio de 32 bytes, se crea la primera vez) y
  `GET /api/publico/ventas/{token}/pdf` entrega solo ese PDF sin autenticacion; la URL base sale de `APP_URL_PUBLICA`.
  `GET /api/fiado/clientes/{id}/recordatorio-whatsapp`: lista las ventas a credito con saldo y su vencimiento, el
  total y las cuentas para deposito; 422 si no debe nada. En ambos, si no se indica celular se usa el del cliente.
- **D109. Caja con fotos (solo frontend).** En el punto de venta, "Lista / Fotos": en fotos los productos salen en
  cuadritos con foto, precio ("desde" si tiene varias presentaciones) y stock; con un toque se agrega la unica
  presentacion y, si hay varias o completos, se elige en una ventanita. En pantallas de menos de 1024 px (tablet)
  arranca en fotos; la eleccion se recuerda en el navegador. Botones de categoria filtran sin escribir (hasta 48).
- **D110. Precio por mayor.** V19 crea `escala_precio` (presentacion, cantidad minima > 1, precio > 0): desde esa
  cantidad cada presentacion cuesta menos (Ej: Unidad S/ 0.50; desde 100 a S/ 0.40). `PUT /api/productos/{id}/
  presentaciones/{pid}/escalas` (solo ADMIN) reemplaza las escalas: maximo 5, cada una mas barata que la lista y que la
  anterior, la cantidad con los decimales de la presentacion; queda en la auditoria. `LineasDocumento` cobra la escala
  mas alta que alcanza la cantidad, asi aplica igual en la venta y la cotizacion sin que el frontend envie precios.
  V19 agrega `tipo_precio` (LISTA, MAYOR, OFERTA) a `venta_detalle` y `cotizacion_detalle`: un precio escrito a mano
  en la cotizacion queda como LISTA. La nota A4, el ticket y la cotizacion imprimen "Precio por mayor" bajo la linea.
  En la caja el carrito recalcula al cambiar la cantidad, tacha el precio de lista y avisa la siguiente escala
  ("Desde 100: S/ 0.40 c/u"); en la cotizacion el precio sigue a la cantidad salvo que el vendedor lo haya cambiado.
- **D111. Ofertas.** V20 agrega a `presentacion` `precio_oferta`, `oferta_desde` y `oferta_hasta` (los tres o
  ninguno; fechas inclusive en hora de Lima). `PUT/DELETE /api/productos/{id}/presentaciones/{pid}/oferta` (solo
  ADMIN): mas barata que la lista, de 1 a 366 dias y sin terminar antes de hoy; queda en la auditoria. Mientras esta
  vigente, `Presentacion.precioPara(cantidad, hoy)` cobra el menor entre la lista, la oferta y la escala por mayor
  que se alcanza, y marca la linea como OFERTA o MAYOR (el que dio el precio). `GET /api/productos?enOferta=true`
  lista los que tienen una oferta vigente. En la caja: boton "Ofertas" junto a las categorias, etiqueta amarilla en
  los cuadritos y en las presentaciones, precio de lista tachado en el carrito; la cotizacion arranca con el precio de
  oferta. La nota, el ticket y la cotizacion imprimen "OFERTA" bajo la linea.
- **D112. Lista de precios y etiquetas.** `GET /api/productos/lista-precios` (cualquier usuario; `categoriaId`,
  `ubicacionId`, `fotos`): PDF A4 con el membrete de la tienda (la indicada, la del usuario o la primera), productos
  activos agrupados por categoria con foto, codigo y precio de cada presentacion; las ofertas vigentes con el precio
  de lista tachado y el precio por mayor. Las fotos salen en JPEG o PNG (`AlmacenImagenes.leerParaDocumento`: la
  carpeta local omite WEBP; Cloudinary entrega una miniatura JPEG). El vendedor la descarga y la manda por WhatsApp.
  `GET /api/productos/etiquetas?productoIds&copias&todas`: hoja A4 de 3 x 8 (aprox. 70 x 37 mm) con nombre,
  presentacion, precio (el de oferta si esta vigente) y codigo de barras Code 128 (el de la presentacion o, si no
  tiene, el codigo del producto), de 1 a 50 copias y maximo 480 etiquetas. En el frontend la imprimen el ADMIN y el
  ALMACENERO eligiendo productos en la lista.
- **D113. Asistente de IA basico por rol.** Pedido del dueno: un asistente de apoyo para cada rol que SOLO consulta y
  responde (no registra ni cambia nada). Usa Claude Haiku 5.5 (`IA_MODELO`, el mas economico) con el SDK oficial de
  Java (`com.anthropic:anthropic-java`) y esfuerzo bajo. La clave va en `ANTHROPIC_API_KEY` del backend (nunca en el
  frontend); sin clave, `GET /api/asistente/estado` dice `configurado: false` y el resto del sistema funciona igual.
  `POST /api/asistente/preguntar` recibe la pregunta y hasta 20 mensajes anteriores (el servidor no guarda chats) y
  hace un bucle de hasta 5 consultas con herramientas de solo lectura que llaman a los servicios de siempre con los
  permisos del usuario: VENDEDOR `buscar_productos` (precios, oferta, por mayor, stock en todas las ubicaciones) y
  `calcular_precio`; ALMACENERO ademas `productos_bajo_minimo` y `pedidos_reposicion_pendientes`; ADMIN ademas
  `ventas_por_tienda`, `productos_mas_vendidos` y `deudores`. Una herramienta de otro rol no se ejecuta aunque el
  modelo la pida. Tope de `IA_PREGUNTAS_POR_DIA` (50) por usuario; el contador esta en memoria (se reinicia al cambiar
  el dia o al reiniciar). `ModeloIa` separa el SDK para probar con un modelo simulado. Guia: `docs/GUIA_CLAVE_IA.md`.
- **D114. Importar productos desde Excel.** Para cargar los catalogos de los proveedores (BALLACK, WUSTER, BUQUE,
  TORAN y los que vengan) sin escribirlos uno por uno. `GET /api/productos/importacion/plantilla` da un .xlsx con la
  hoja `Productos` (una fila por presentacion; las filas con el mismo codigo son el mismo producto y sus datos salen de
  la primera), un `Ejemplo`, `Instrucciones` y `Listas` (presentaciones de `unidad_medida` y categorias). Unidad base y
  Principal tienen lista desplegable; Codigo y Codigo de barras son texto para no perder ceros a la izquierda.
  `POST /api/productos/importacion` (multipart `archivo`) con `confirmar=false` solo lee y valida y devuelve la vista
  previa y los errores por fila (con el numero de fila que ve el usuario en Excel); con `confirmar=true` guarda todo o
  nada en una transaccion: crea las categorias que falten y cada producto con `ProductoService.crear` (mismas reglas y
  auditoria que el formulario). Un codigo que ya existe se omite: importar nunca modifica productos existentes (para
  cambiar precios se usa el sistema). El costo opcional va a `costo_referencia` y recalcula el precio sugerido. Acepta
  coma o punto decimal, "S/" y sinonimos de unidad (und, kg, mts). Tope: 5000 filas y 20 presentaciones por producto.
  Solo ADMIN (la plantilla tambien).
- **D115. Catálogo de RUMI IMPORT en Excel.** `docs/catalogos/catalogo-rumi-import.xlsx` (676 productos, 1084
  presentaciones) se genera con `docs/catalogos/generar_catalogo_rumi.py` a partir del texto de los PDF. Se usan los
  códigos del proveedor cuando existen (como texto, con ceros a la izquierda) y códigos con prefijo de marca cuando no
  (`TOR-`, `WUS-`, `BAL-`, `BUQ-`). Los precios son simulados y lo asumido o los errores del catálogo quedan en la
  columna Observaciones. Para no llenar la caja de categorías se reutilizan las de V2 y V9 y solo se agregan 5.
  Las cadenas grado 30 se cuentan en metros y tienen la presentación "Kilo" con factor = metros por kilo (del peso por
  100 m del catálogo), así se venden por metro o por kilo sin otra unidad base.
- **D116. Mapa del almacén.** Pedido: que hasta un niño encuentre un producto desde la puerta. V21 agrega a `stock`
  `pasillo` (ROJO, AZUL, VERDE, NARANJA), `estante` (1 a 5, el 1 junto a la entrada del pasillo) y `nivel` (1 abajo,
  2 al medio, 3 arriba), los tres juntos o ninguno (CHECK). El plano es fijo (puerta abajo al centro, pasillo de
  entrada, rojo y azul a la izquierda, verde y naranja a la derecha, estantes a la izquierda de cada camino) y está
  igual en `PasilloAlmacen` y en `src/logica/mapaAlmacen.ts` del frontend. `PUT /api/inventario/stock/ubicacion-fisica`
  acepta pasillo, estante y nivel y arma el texto `ubicacion_fisica` ("Pasillo Rojo, estante 3, arriba"), así las
  listas, la guía de traslado y el asistente siguen usando el texto; con solo texto libre el producto sale del mapa.
  `GET /api/inventario/mapa` (cualquier usuario, solo lectura, como la disponibilidad) devuelve los productos activos
  ubicados. El frontend dibuja el plano en SVG, la ruta desde la puerta con tramos rectos y los pasos en palabras
  simples (hacia dónde girar, qué estante contar y dónde mirar). Los datos de demostración se ubican solos al arrancar.
- **D117. Stock leído en empaques.** El stock sigue guardado en unidad base; `StockResponse` y `ResumenStockResponse`
  traen `empaques` (presentaciones activas con factor mayor que 1, de mayor a menor) y el frontend lo lee como lo
  cuenta el personal: 2100 u = "2 millares y 1 ciento", 1250 u = "1 millar, 2 cientos y 50 sueltas". Solo se
  encadenan empaques que caben exacto uno dentro del otro (millar > ciento; la docena de 12 no cabe en un ciento),
  para no mezclar docenas con cientos. Al pasar el mouse se ve para cuántos empaques alcanza de cada tipo ("Alcanza
  para 2 millares · 21 cientos"). No cambia el esquema ni cómo se guarda el stock.
- **D118. Calendario de cobranzas y entregas.** `GET /api/calendario?desde&hasta&ubicacionId` (ADMIN y VENDEDOR; el
  vendedor solo su tienda, como el fiado) junta tres fuentes que ya existían o se completan aquí: fiados con saldo por
  su `fecha_vencimiento` (COBRANZA), encargos pendientes por su nueva `fecha_entrega` (ENTREGA, V22, opcional, desde
  hoy hasta un año, editable con `PUT /api/encargos/{id}/fecha-entrega`) y cotizaciones no anuladas ni convertidas
  por su `fecha_validez` (COTIZACION, para llamar al cliente antes de que venza). Rango máximo 62 días (la pantalla
  pide las 6 semanas del mes); por defecto el mes actual. `atrasados` trae aparte las cobranzas vencidas y entregas
  atrasadas de hasta 2 años atrás aunque estén fuera del rango, y se cuentan los fiados y encargos sin fecha para
  avisar que no aparecen. Índices parciales en V22 para leer solo lo pendiente. No se guarda nada nuevo para el
  calendario: es una vista de lo que ya existe. En la pantalla cada tarea lleva su acción (ver la venta y cobrar,
  recordar por WhatsApp, cambiar la fecha del encargo, ver la cotización).
- **D119. Mapa del almacén en 3D dibujado.** Pedido: que se vea "más gráfico" sin conexiones ni librerías nuevas.
  `PlanoAlmacen3D` dibuja en SVG el mismo almacén del plano con una proyección axonométrica girada 30 grados (no 45
  como un isométrico clásico) para que la puerta quede abajo y "a tu izquierda" sea la izquierda de la pantalla. Los
  estantes tienen altura con sus 3 niveles en la cara que da al pasillo, cajitas donde hay productos, letreros de
  colores en la pared del fondo y un muñequito que camina desde la puerta (SMIL `animateMotion`; con "reducir
  movimiento" aparece ya al final). La geometría sale de `src/logica/mapaAlmacen.ts`, así el camino y los pasos son
  los mismos. El plano 2D se queda: un selector "Ver en 3D / Ver plano" cambia la vista y se recuerda en el navegador
  (`ferreteria.vistaMapa`, 3D por defecto). Si el 3D no convence, basta con revertir el commit del frontend.
- **D120. Textos sin código, freno de contraseñas y mensajes en castellano.** Revisión de seguridad con ataques
  reales contra la API (números negativos, inyección SQL, HTML en nombres, caracteres invisibles, textos gigantes,
  orden inyectado, sin token, token alterado, rol equivocado, contraseñas en serie).
  1. `TextoSeguro` + `TextoSeguroConfig`: un deserializador de Jackson revisa todos los textos de todas las
     solicitudes JSON, así ninguna pantalla nueva se olvida de la regla. Rechaza etiquetas HTML y scripts
     (`<letra`, `</`, `<!`, `<?`, `javascript:`) y caracteres de control salvo salto de línea y tabulador. Acepta
     los símbolos de ferretería (3/8", N°, Ø, 25%, A&B, "menor < 5"). Las contraseñas no se revisan. La importación
     de Excel aplica la misma regla a cada celda y el frontend la repite en `textoSeguro()` (zod) para avisar al
     escribir. React ya escapaba el texto al mostrarlo; esto evita que el código llegue a PDF, etiquetas o WhatsApp.
  2. `IntentosLogin`: 5 contraseñas equivocadas seguidas bloquean ese usuario 15 minutos (429
     DEMASIADOS_INTENTOS), aunque luego acierte; un acierto antes borra los fallos. En memoria (un solo servidor).
     Se bloquea por usuario y no por IP porque las tiendas pueden salir a internet con la misma IP.
  3. `spring.web.locale=es_PE` fijo: los mensajes de Bean Validation salen en castellano.
