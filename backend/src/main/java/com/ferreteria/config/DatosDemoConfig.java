package com.ferreteria.config;

import com.ferreteria.entity.enums.PasilloAlmacen;
import com.ferreteria.entity.Categoria;
import com.ferreteria.entity.Cliente;
import com.ferreteria.entity.Completo;
import com.ferreteria.entity.CompletoComponente;
import com.ferreteria.entity.Empresa;
import com.ferreteria.entity.Presentacion;
import com.ferreteria.entity.Producto;
import com.ferreteria.entity.Proveedor;
import com.ferreteria.entity.SerieCorrelativo;
import com.ferreteria.entity.Stock;
import com.ferreteria.entity.Ubicacion;
import com.ferreteria.entity.Usuario;
import com.ferreteria.entity.enums.Rol;
import com.ferreteria.entity.enums.TipoDocumentoIdentidad;
import com.ferreteria.entity.enums.TipoDocumentoVenta;
import com.ferreteria.entity.enums.TipoMovimiento;
import com.ferreteria.entity.enums.TipoUbicacion;
import com.ferreteria.entity.enums.UnidadBase;
import com.ferreteria.repository.CategoriaRepository;
import com.ferreteria.repository.ClienteRepository;
import com.ferreteria.repository.CompletoRepository;
import com.ferreteria.repository.EmpresaRepository;
import com.ferreteria.repository.ProductoRepository;
import com.ferreteria.repository.ProveedorRepository;
import com.ferreteria.repository.SerieCorrelativoRepository;
import com.ferreteria.repository.StockRepository;
import com.ferreteria.repository.UbicacionRepository;
import com.ferreteria.repository.UsuarioRepository;
import com.ferreteria.service.ReglaDecimales;
import com.ferreteria.service.stock.LineaMovimiento;
import com.ferreteria.util.BusquedaTexto;
import com.ferreteria.service.stock.MovimientoStockService;
import com.ferreteria.service.stock.OrigenMovimiento;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Datos de demostracion para probar el sistema apenas se levanta. SOLO en el perfil "dev" (nunca en produccion
 * ni en las migraciones). Se cargan una sola vez: si ya existe el "Almacen Central" no hace nada.
 * <p>
 * La contrasena de los usuarios de demostracion viene de la variable DEMO_PASSWORD (no esta en el codigo).
 * El stock inicial se registra con el mismo servicio que usa el sistema, asi queda en el kardex.
 */
@Slf4j
@Component
@Profile("dev")
@Order(2) // despues de crear el admin inicial
@RequiredArgsConstructor
public class DatosDemoConfig implements ApplicationRunner {

    private static final String ALMACEN = "Almacen Central";

    /** Tipo, acabado y medida de los productos que se diferencian por tamano (pernos y tornillos). */
    private static final Map<String, String[]> ATRIBUTOS = Map.of(
            "PER-3802", new String[]{"Hexagonal", "Zincado", "3/8 X 2"},
            "TOR-0610", new String[]{"Drywall", "Fosfatado", "6 X 1"},
            "CLA-0200", new String[]{"Con cabeza", null, "2"});

    private final EmpresaRepository empresaRepository;
    private final CompletoRepository completoRepository;
    private final UbicacionRepository ubicacionRepository;
    private final UsuarioRepository usuarioRepository;
    private final CategoriaRepository categoriaRepository;
    private final ProductoRepository productoRepository;
    private final ProveedorRepository proveedorRepository;
    private final ClienteRepository clienteRepository;
    private final SerieCorrelativoRepository serieRepository;
    private final StockRepository stockRepository;
    private final MovimientoStockService movimientoStock;
    private final PasswordEncoder passwordEncoder;
    private final TransactionTemplate transactionTemplate;

    @Value("${app.demo.password:}")
    private String passwordDemo;

    @Override
    public void run(ApplicationArguments args) {
        if (ubicacionRepository.existsByNombre(ALMACEN)) {
            log.info("Datos de demostracion ya cargados");
            transactionTemplate.executeWithoutResult(estado -> ubicarEnMapa());
            return;
        }
        if (passwordDemo == null || passwordDemo.isBlank()) {
            log.warn("Perfil dev sin DEMO_PASSWORD: no se cargan los datos de demostracion");
            return;
        }
        Usuario admin = usuarioRepository.findAll().stream()
                .filter(u -> u.getRol() == Rol.ADMIN && u.isActivo()).findFirst().orElse(null);
        if (admin == null) {
            log.warn("No hay un ADMIN (configure ADMIN_PASSWORD): no se cargan los datos de demostracion");
            return;
        }
        transactionTemplate.executeWithoutResult(estado -> {
            cargar(admin);
            ubicarEnMapa();
        });
        log.info("Datos de demostracion cargados (usuarios: vendedor1, vendedor2, almacen1)");
    }

    /**
     * Lugar de los productos de demostracion en el mapa del almacen central, agrupados como en una ferreteria:
     * pasillo rojo pernos y clavos, azul herramientas y cerrajeria, verde electricidad y gasfiteria, naranja pintura,
     * cadenas y cables. Solo llena los que no tienen lugar (asi tambien sirve para bases ya cargadas).
     */
    private void ubicarEnMapa() {
        Ubicacion almacen = ubicacionRepository.findAll().stream().filter(u -> ALMACEN.equals(u.getNombre()))
                .findFirst().orElse(null);
        if (almacen == null) {
            return;
        }
        Object[][] lugares = {
                {"PER-3802", PasilloAlmacen.ROJO, 1, 2}, {"TUE-38", PasilloAlmacen.ROJO, 1, 3},
                {"ARA-38", PasilloAlmacen.ROJO, 1, 1}, {"CLA-0200", PasilloAlmacen.ROJO, 3, 2},
                {"CLA-KG03", PasilloAlmacen.ROJO, 3, 1}, {"TOR-0610", PasilloAlmacen.ROJO, 4, 3},
                {"MAR-0016", PasilloAlmacen.AZUL, 2, 2}, {"BIS-0303", PasilloAlmacen.AZUL, 4, 2},
                {"CAN-0040", PasilloAlmacen.AZUL, 4, 3}, {"FOC-LED9", PasilloAlmacen.VERDE, 1, 3},
                {"CIN-AIS3", PasilloAlmacen.VERDE, 1, 2}, {"CAB-THW14", PasilloAlmacen.VERDE, 2, 1},
                {"TUB-PVC12", PasilloAlmacen.VERDE, 5, 1}, {"PIN-LTXB", PasilloAlmacen.NARANJA, 1, 1},
                {"CAD-0516", PasilloAlmacen.NARANJA, 3, 1}, {"ALA-N16", PasilloAlmacen.NARANJA, 3, 2},
                {"MAN-JAR12", PasilloAlmacen.NARANJA, 5, 2}};
        java.util.Map<String, Long> ids = new java.util.HashMap<>();
        productoRepository.findAll().forEach(p -> ids.put(p.getCodigo(), p.getId()));
        for (Object[] lugar : lugares) {
            java.util.Optional.ofNullable(ids.get((String) lugar[0]))
                    .flatMap(id -> stockRepository.findByProductoIdAndUbicacionId(id, almacen.getId()))
                    .filter(st -> st.getPasillo() == null)
                    .ifPresent(st -> {
                        PasilloAlmacen pasillo = (PasilloAlmacen) lugar[1];
                        st.setPasillo(pasillo);
                        st.setEstante((Integer) lugar[2]);
                        st.setNivel((Integer) lugar[3]);
                        st.setUbicacionFisica(pasillo.texto((Integer) lugar[2], (Integer) lugar[3]));
                    });
        }
    }

    private void cargar(Usuario admin) {
        // Empresa de la Tienda Centro: datos de la tarjeta del negocio (Bonifaz & Cia, Pernos y afines)
        Empresa constructor = empresa("10076281047", "Romel Bonifaz Valladares", "Bonifaz & Cia");
        constructor.setLema("Pernos y afines");
        constructor.setTelefono("950 104 503 / 947 319 013");
        constructor.setDatosBancarios("BBVA Continental: 0011-0814-0219320979\n"
                + "C.C.I.: 011-814-000219320979-14\nTitular: Romel Bonifaz Valladares");
        Empresa laLlave = empresa("20609876542", "Ferreteria La Llave E.I.R.L.", "La Llave");
        Ubicacion almacen = ubicacion(ALMACEN, TipoUbicacion.ALMACEN, null, "Av. Industrial 450, Ate");
        Ubicacion centro = ubicacion("Tienda Centro", TipoUbicacion.TIENDA, constructor, "Jr. Ayacucho 120, Lima");
        Ubicacion norte = ubicacion("Tienda Norte", TipoUbicacion.TIENDA, laLlave, "Av. Tupac Amaru 2300, Comas");
        serie(centro, "NV01");
        serie(norte, "NV02");

        usuario("vendedor1", "Carla Mendoza (Tienda Centro)", Rol.VENDEDOR, centro);
        usuario("vendedor2", "Luis Ramos (Tienda Norte)", Rol.VENDEDOR, norte);
        usuario("almacen1", "Pedro Huaman (Almacen)", Rol.ALMACENERO, almacen);

        proveedor("20100070970", "Aceros Arequipa Distribuidora S.A.", "Rosa Vega", "945678901");
        proveedor("20512345671", "Importadora Ferretera del Peru S.A.C.", "Jorge Salas", "987111222");
        cliente("Juan Perez Quispe", TipoDocumentoIdentidad.DNI, "41234567", "987654321");
        cliente("Constructora Los Andes S.A.C.", TipoDocumentoIdentidad.RUC, "20512345678", "965432108");
        cliente("Maria Lopez Rojas", TipoDocumentoIdentidad.NINGUNO, null, "912345678");

        Map<String, Categoria> categorias = categoriaRepository.findAll().stream()
                .collect(Collectors.toMap(Categoria::getNombre, Function.identity()));
        List<Producto> productos = List.of(
                producto("CLA-0200", "Clavo de acero 2\"", "Clavos y tornillos", categorias, UnidadBase.UNIDAD,
                        p("Unidad", "1", "0.10"), p("Ciento", "100", "8.00"), p("Millar", "1000", "70.00")),
                producto("TOR-0610", "Tornillo drywall 6 x 1\"", "Clavos y tornillos", categorias, UnidadBase.UNIDAD,
                        p("Unidad", "1", "0.15"), p("Ciento", "100", "12.00")),
                producto("PER-3802", "Perno hexagonal 3/8 x 2\"", "Pernos y tuercas", categorias, UnidadBase.UNIDAD,
                        p("Unidad", "1", "0.80"), p("Caja x 50", "50", "35.00")),
                producto("BIS-0303", "Bisagra capuchina 3\"", "Bisagras y cerrajeria", categorias, UnidadBase.UNIDAD,
                        p("Unidad", "1", "3.50"), p("Par", "2", "6.50")),
                producto("CAN-0040", "Candado de bronce 40 mm", "Bisagras y cerrajeria", categorias,
                        UnidadBase.UNIDAD, p("Unidad", "1", "28.00")),
                producto("MAR-0016", "Martillo de una 16 oz", "Herramientas", categorias, UnidadBase.UNIDAD,
                        p("Unidad", "1", "35.00")),
                producto("FOC-LED9", "Foco LED 9 W luz blanca", "Electricidad", categorias, UnidadBase.UNIDAD,
                        p("Unidad", "1", "6.50"), p("Caja x 10", "10", "60.00")),
                producto("CIN-AIS3", "Cinta aislante 3M negra", "Electricidad", categorias, UnidadBase.UNIDAD,
                        p("Unidad", "1", "4.50")),
                producto("TUB-PVC12", "Tubo PVC 1/2\" x 5 m", "Gasfiteria", categorias, UnidadBase.UNIDAD,
                        p("Unidad", "1", "9.90")),
                producto("PIN-LTXB", "Pintura latex blanco (galon)", "Pinturas", categorias, UnidadBase.UNIDAD,
                        p("Galon", "1", "45.00")),
                producto("CLA-KG03", "Clavo para madera 3\" (a granel)", "Clavos y tornillos", categorias,
                        UnidadBase.KILO, p("Kilo", "1", "7.00"), p("Medio kilo", "0.5", "3.80"),
                        p("Cuarto de kilo", "0.25", "2.00")),
                producto("ALA-N16", "Alambre negro N 16", "Cadenas y cables", categorias, UnidadBase.KILO,
                        p("Kilo", "1", "6.50"), p("Medio kilo", "0.5", "3.50")),
                producto("CAB-THW14", "Cable THW 14 AWG", "Electricidad", categorias, UnidadBase.METRO,
                        p("Metro", "1", "1.30"), p("Rollo 100 m", "100", "115.00")),
                producto("CAD-0516", "Cadena galvanizada 5/16\"", "Cadenas y cables", categorias, UnidadBase.METRO,
                        p("Metro", "1", "9.00")),
                producto("MAN-JAR12", "Manguera de jardin 1/2\"", "Otros", categorias, UnidadBase.METRO,
                        p("Metro", "1", "2.50"), p("Rollo 25 m", "25", "55.00")),
                producto("TUE-38", "Tuerca hexagonal 3/8\"", "Pernos y tuercas", categorias, UnidadBase.UNIDAD,
                        p("Unidad", "1", "0.20"), p("Ciento", "100", "15.00")),
                producto("ARA-38", "Arandela plana 3/8\"", "Pernos y tuercas", categorias, UnidadBase.UNIDAD,
                        p("Unidad", "1", "0.10"), p("Ciento", "100", "7.00")));

        // Stock inicial (unidad base): almacen, Tienda Centro, Tienda Norte
        int[][] cantidades = {
                {20000, 3000, 2000}, {5000, 800, 600}, {1000, 150, 100}, {300, 40, 30}, {60, 10, 8},
                {40, 8, 6}, {200, 40, 30}, {150, 30, 25}, {120, 20, 15}, {50, 10, 8},
                {300, 50, 40}, {200, 30, 25}, {2000, 300, 200}, {300, 50, 40}, {500, 100, 75},
                {3000, 500, 400}, {3000, 500, 400}};
        List<Ubicacion> ubicaciones = List.of(almacen, centro, norte);
        for (int u = 0; u < ubicaciones.size(); u++) {
            int columna = u;
            List<LineaMovimiento> lineas = IntStream.range(0, productos.size())
                    .mapToObj(i -> LineaMovimiento.de(productos.get(i), BigDecimal.valueOf(cantidades[i][columna])))
                    .toList();
            movimientoStock.aplicar(ubicaciones.get(u), TipoMovimiento.INVENTARIO_INICIAL, lineas,
                    OrigenMovimiento.ajuste(admin, "Inventario inicial (datos de demostracion)"));
        }
        // Minimos para que el reporte de stock bajo muestre algo (candados y martillos en tiendas)
        stockMinimo(productos.get(4), centro, "12");
        stockMinimo(productos.get(5), norte, "10");
        stockMinimo(productos.get(9), almacen, "60");

        // Completos (pedido del dueno): el perno con tuerca y arandela, y la bisagra con sus tornillos
        Producto perno = productos.get(2);
        Producto tuerca = productos.get(15);
        Producto arandela = productos.get(16);
        completo(perno, "Completo", "1.00", perno, 1, tuerca, 1, arandela, 1);
        completo(perno, "Con tuerca", "0.95", perno, 1, tuerca, 1);
        completo(productos.get(3), "Con tornillos", "4.20", productos.get(3), 1, productos.get(1), 6);
    }

    /** Completo con sus piezas: pares (producto, cantidad) usando la presentacion principal de cada pieza. */
    private void completo(Producto producto, String nombre, String precio, Object... piezas) {
        Completo completo = new Completo();
        completo.setProducto(producto);
        completo.setNombre(nombre);
        completo.setPrecioVenta(new BigDecimal(precio));
        for (int i = 0; i < piezas.length; i += 2) {
            Producto pieza = (Producto) piezas[i];
            CompletoComponente componente = new CompletoComponente();
            componente.setProducto(pieza);
            componente.setPresentacion(pieza.getPresentaciones().getFirst());
            componente.setCantidad(BigDecimal.valueOf((Integer) piezas[i + 1]));
            completo.agregarComponente(componente);
        }
        completoRepository.save(completo);
    }

    private Empresa empresa(String ruc, String razonSocial, String nombreComercial) {
        Empresa empresa = new Empresa();
        empresa.setRuc(ruc);
        empresa.setRazonSocial(razonSocial);
        empresa.setNombreComercial(nombreComercial);
        return empresaRepository.save(empresa);
    }

    private Ubicacion ubicacion(String nombre, TipoUbicacion tipo, Empresa empresa, String direccion) {
        Ubicacion ubicacion = new Ubicacion();
        ubicacion.setNombre(nombre);
        ubicacion.setTipo(tipo);
        ubicacion.setEmpresa(empresa);
        ubicacion.setDireccion(direccion);
        return ubicacionRepository.save(ubicacion);
    }

    private void serie(Ubicacion tienda, String codigo) {
        SerieCorrelativo serie = new SerieCorrelativo();
        serie.setUbicacion(tienda);
        serie.setTipoDocumento(TipoDocumentoVenta.NOTA_VENTA);
        serie.setSerie(codigo);
        serieRepository.save(serie);
    }

    private void usuario(String username, String nombres, Rol rol, Ubicacion ubicacion) {
        if (usuarioRepository.existsByUsername(username)) {
            return;
        }
        Usuario usuario = new Usuario();
        usuario.setUsername(username);
        usuario.setNombres(nombres);
        usuario.setRol(rol);
        usuario.setUbicacion(ubicacion);
        usuario.setPasswordHash(passwordEncoder.encode(passwordDemo));
        usuarioRepository.save(usuario);
    }

    private void proveedor(String ruc, String razonSocial, String contacto, String telefono) {
        Proveedor proveedor = new Proveedor();
        proveedor.setRuc(ruc);
        proveedor.setRazonSocial(razonSocial);
        proveedor.setContacto(contacto);
        proveedor.setTelefono(telefono);
        proveedorRepository.save(proveedor);
    }

    private void cliente(String nombre, TipoDocumentoIdentidad tipo, String numero, String telefono) {
        Cliente cliente = new Cliente();
        cliente.setNombre(nombre);
        cliente.setTipoDocumento(tipo);
        cliente.setNumeroDocumento(numero);
        cliente.setTelefono(telefono);
        clienteRepository.save(cliente);
    }

    private Producto producto(String codigo, String nombre, String categoria, Map<String, Categoria> categorias,
                              UnidadBase unidad, Presentacion... presentaciones) {
        Producto producto = new Producto();
        producto.setCodigo(codigo);
        producto.setNombre(nombre);
        producto.setCategoria(categorias.get(categoria));
        producto.setUnidadBase(unidad);
        producto.setMarca("VARIADO");
        String[] atributos = ATRIBUTOS.getOrDefault(codigo, new String[3]);
        producto.setTipo(atributos[0]);
        producto.setAcabado(atributos[1]);
        producto.setMedida(atributos[2]);
        // Indice de la busqueda por palabras ("per hex zin"); el service lo calcula igual al crear por la API
        producto.setTerminoBusqueda(BusquedaTexto.indice(codigo, nombre, producto.getMarca(), atributos[0],
                atributos[1], atributos[2]));
        for (int i = 0; i < presentaciones.length; i++) {
            presentaciones[i].setPrincipal(i == 0);
            presentaciones[i].setDecimales(ReglaDecimales.porUnidadBase(unidad));
            producto.agregarPresentacion(presentaciones[i]);
        }
        return productoRepository.save(producto);
    }

    private static Presentacion p(String nombre, String factor, String precio) {
        Presentacion presentacion = new Presentacion();
        presentacion.setNombre(nombre);
        presentacion.setFactor(new BigDecimal(factor));
        presentacion.setPrecioVenta(new BigDecimal(precio));
        return presentacion;
    }

    private void stockMinimo(Producto producto, Ubicacion ubicacion, String minimo) {
        Stock stock = stockRepository.findByProductoIdAndUbicacionId(producto.getId(), ubicacion.getId())
                .orElseThrow();
        stock.setStockMinimo(new BigDecimal(minimo));
    }
}
