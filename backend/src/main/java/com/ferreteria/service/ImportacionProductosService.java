package com.ferreteria.service;

import com.ferreteria.dto.catalogo.ImportacionResponse;
import com.ferreteria.dto.catalogo.ImportacionResponse.ErrorFila;
import com.ferreteria.dto.catalogo.ImportacionResponse.Omitido;
import com.ferreteria.dto.catalogo.ImportacionResponse.ProductoLeido;
import com.ferreteria.dto.catalogo.PresentacionRequest;
import com.ferreteria.dto.catalogo.PresentacionResponse;
import com.ferreteria.dto.catalogo.ProductoCrearRequest;
import com.ferreteria.dto.catalogo.ProductoResponse;
import com.ferreteria.entity.Categoria;
import com.ferreteria.entity.Presentacion;
import com.ferreteria.entity.enums.EntidadAuditada;
import com.ferreteria.entity.enums.UnidadBase;
import com.ferreteria.exception.ApiException;
import com.ferreteria.exception.ReglaNegocioException;
import com.ferreteria.repository.CategoriaRepository;
import com.ferreteria.repository.PresentacionRepository;
import com.ferreteria.repository.ProductoRepository;
import com.ferreteria.repository.UnidadMedidaRepository;
import com.ferreteria.service.documentos.PlantillaImportacion;
import com.ferreteria.service.documentos.PlantillaImportacion.Columna;
import com.ferreteria.util.Montos;
import com.ferreteria.util.TextoSeguro;
import com.ferreteria.util.Validar;
import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Carga masiva de productos desde la plantilla de Excel. Primero lee y valida todo (vista previa); solo si se
 * confirma y no hay errores crea las categorias nuevas y los productos, con las mismas reglas que el formulario.
 * Un codigo que ya existe en el sistema se omite: la importacion nunca modifica productos existentes.
 */
@Service
@RequiredArgsConstructor
public class ImportacionProductosService {

    private static final int MAX_PRESENTACIONES = 20;
    private static final int MAX_PREVIA = 50;
    private static final List<Columna> OBLIGATORIAS = List.of(Columna.CODIGO, Columna.NOMBRE, Columna.CATEGORIA,
            Columna.UNIDAD_BASE, Columna.PRESENTACION, Columna.FACTOR, Columna.PRECIO);

    private final ProductoService productoService;
    private final ProductoRepository productoRepository;
    private final PresentacionRepository presentacionRepository;
    private final CategoriaRepository categoriaRepository;
    private final UnidadMedidaRepository unidadMedidaRepository;
    private final AuditoriaService auditoria;

    @Transactional(readOnly = true)
    public byte[] plantilla() {
        List<String> presentaciones = unidadMedidaRepository.findByActivoTrueOrderByIdAsc().stream()
                .map(u -> u.getNombre() + "|" + (u.getFactorSugerido() == null ? "" : u.getFactorSugerido().stripTrailingZeros().toPlainString()))
                .toList();
        List<String> categorias = categoriaRepository.findAll().stream()
                .filter(Categoria::isActivo).map(Categoria::getNombre).sorted().toList();
        return PlantillaImportacion.generar(presentaciones, categorias);
    }

    /**
     * @param confirmar false = solo vista previa; true = guarda si no hay errores (todo o nada)
     */
    @Transactional
    public ImportacionResponse importar(MultipartFile archivo, boolean confirmar) {
        List<Fila> filas = leer(archivo);
        Lectura lectura = validar(filas);
        boolean guardar = confirmar && lectura.errores.isEmpty() && !lectura.productos.isEmpty();
        if (guardar) {
            guardar(lectura);
        }
        List<ProductoLeido> previa = lectura.productos.stream().limit(MAX_PREVIA).map(ProductoNuevo::resumen).toList();
        int presentaciones = lectura.productos.stream().mapToInt(p -> p.presentaciones.size()).sum();
        return new ImportacionResponse(guardar, filas.size(), lectura.productos.size(), presentaciones,
                List.copyOf(lectura.categoriasNuevas.values()), lectura.omitidos, lectura.errores, previa);
    }

    // ---------- lectura del Excel ----------

    /** Una fila con datos del Excel: numero (como lo ve el usuario en Excel) y el texto de cada columna. */
    record Fila(int numero, Map<Columna, String> valores) {
        String valor(Columna columna) {
            String v = valores.get(columna);
            return v == null || v.isBlank() ? null : v.trim().replaceAll("\\s+", " ");
        }
    }

    private List<Fila> leer(MultipartFile archivo) {
        if (archivo == null || archivo.isEmpty()) {
            throw new ReglaNegocioException("Adjunta el archivo de Excel con los productos");
        }
        try (InputStream entrada = archivo.getInputStream(); Workbook libro = WorkbookFactory.create(entrada)) {
            Sheet hoja = libro.getSheet(PlantillaImportacion.HOJA_PRODUCTOS);
            if (hoja == null) {
                hoja = libro.getSheetAt(0);
            }
            return leerHoja(hoja);
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new ReglaNegocioException("El archivo no es un Excel válido (.xlsx). Usa la plantilla del sistema");
        }
    }

    private static List<Fila> leerHoja(Sheet hoja) {
        DataFormatter formato = new DataFormatter(Locale.ROOT);
        int filaTitulos = -1;
        Map<Columna, Integer> posiciones = new EnumMap<>(Columna.class);
        for (int r = hoja.getFirstRowNum(); r <= Math.min(hoja.getLastRowNum(), 10) && filaTitulos < 0; r++) {
            Row fila = hoja.getRow(r);
            if (fila == null) {
                continue;
            }
            Map<Columna, Integer> encontradas = new EnumMap<>(Columna.class);
            for (Cell celda : fila) {
                Columna columna = columnaPorTitulo(formato.formatCellValue(celda));
                if (columna != null) {
                    encontradas.putIfAbsent(columna, celda.getColumnIndex());
                }
            }
            if (encontradas.containsKey(Columna.CODIGO) && encontradas.containsKey(Columna.NOMBRE)) {
                filaTitulos = r;
                posiciones.putAll(encontradas);
            }
        }
        if (filaTitulos < 0) {
            throw new ReglaNegocioException("No se encontró la fila de títulos (Código, Nombre...). Usa la plantilla del sistema");
        }
        List<String> faltan = OBLIGATORIAS.stream().filter(c -> !posiciones.containsKey(c))
                .map(c -> c.titulo.replace(" *", "")).toList();
        if (!faltan.isEmpty()) {
            throw new ReglaNegocioException("Faltan columnas en el Excel: " + String.join(", ", faltan));
        }
        List<Fila> filas = new ArrayList<>();
        for (int r = filaTitulos + 1; r <= hoja.getLastRowNum(); r++) {
            Row fila = hoja.getRow(r);
            if (fila == null) {
                continue;
            }
            Map<Columna, String> valores = new EnumMap<>(Columna.class);
            boolean vacia = true;
            for (Map.Entry<Columna, Integer> p : posiciones.entrySet()) {
                String valor = texto(fila.getCell(p.getValue()), formato);
                if (valor != null && !valor.isBlank()) {
                    valores.put(p.getKey(), valor);
                    vacia = vacia && p.getKey() == Columna.OBSERVACIONES;
                }
            }
            if (!vacia) {
                filas.add(new Fila(r + 1, valores));
            }
            if (filas.size() > PlantillaImportacion.MAX_FILAS) {
                throw new ReglaNegocioException("El Excel tiene más de " + PlantillaImportacion.MAX_FILAS
                        + " filas. Divídelo en varios archivos");
            }
        }
        return filas;
    }

    /** Los numeros enteros grandes (codigos) se leen completos, sin ".0" ni notacion cientifica. */
    private static String texto(Cell celda, DataFormatter formato) {
        if (celda == null) {
            return null;
        }
        CellType tipo = celda.getCellType() == CellType.FORMULA ? celda.getCachedFormulaResultType() : celda.getCellType();
        if (tipo == CellType.NUMERIC && !org.apache.poi.ss.usermodel.DateUtil.isCellDateFormatted(celda)) {
            return BigDecimal.valueOf(celda.getNumericCellValue()).stripTrailingZeros().toPlainString();
        }
        return formato.formatCellValue(celda);
    }

    private static Columna columnaPorTitulo(String titulo) {
        String buscado = normalizar(titulo);
        if (buscado.isEmpty()) {
            return null;
        }
        for (Columna c : Columna.values()) {
            if (normalizar(c.titulo).equals(buscado)) {
                return c;
            }
        }
        return null;
    }

    /** "Código *" -> "codigo"; "Precio venta S/ *" -> "precioventas". */
    static String normalizar(String texto) {
        if (texto == null) {
            return "";
        }
        String sinAcentos = Normalizer.normalize(texto, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return sinAcentos.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    // ---------- validacion ----------

    private static final class ProductoNuevo {
        final int fila;
        final String codigo;
        String nombre;
        String categoria;
        String marca;
        UnidadBase unidadBase;
        String tipo;
        String medida;
        String acabado;
        String descripcion;
        final List<PresentacionRequest> presentaciones = new ArrayList<>();
        final Map<String, BigDecimal> costos = new HashMap<>();

        ProductoNuevo(int fila, String codigo) {
            this.fila = fila;
            this.codigo = codigo;
        }

        ProductoLeido resumen() {
            return new ProductoLeido(codigo, nombre, categoria, marca, unidadBase == null ? null : unidadBase.name(),
                    presentaciones.stream().map(p -> p.nombre() + " S/ " + Montos.dinero(p.precioVenta()).toPlainString()).toList());
        }
    }

    private static final class Lectura {
        final List<ProductoNuevo> productos = new ArrayList<>();
        final List<Omitido> omitidos = new ArrayList<>();
        final List<ErrorFila> errores = new ArrayList<>();
        /** minusculas -> nombre como se escribio la primera vez */
        final Map<String, String> categoriasNuevas = new LinkedHashMap<>();
    }

    private Lectura validar(List<Fila> filas) {
        Lectura lectura = new Lectura();
        if (filas.isEmpty()) {
            lectura.errores.add(new ErrorFila(0, null, "El Excel no tiene productos: llena la hoja \"Productos\" desde la fila 2"));
            return lectura;
        }
        Map<String, List<Fila>> porCodigo = new LinkedHashMap<>();
        for (Fila fila : filas) {
            String codigo = fila.valor(Columna.CODIGO);
            // Las celdas no pasan por el filtro del JSON: se revisan aqui con la misma regla
            for (Columna columna : Columna.values()) {
                String problema = TextoSeguro.problema(fila.valor(columna));
                if (problema != null) {
                    lectura.errores.add(new ErrorFila(fila.numero(), codigo, columna.titulo.replace(" *", "") + ": " + problema));
                }
            }
            if (codigo == null) {
                lectura.errores.add(new ErrorFila(fila.numero(), null, "Falta el código"));
            } else {
                porCodigo.computeIfAbsent(codigo.toUpperCase(Locale.ROOT), k -> new ArrayList<>()).add(fila);
            }
        }
        Set<String> categoriasExistentes = new HashSet<>();
        categoriaRepository.findAll().forEach(c -> categoriasExistentes.add(c.getNombre().toLowerCase(Locale.ROOT)));
        Set<String> codigosBarras = new HashSet<>();

        for (List<Fila> grupo : porCodigo.values()) {
            Fila primera = grupo.getFirst();
            String codigo = primera.valor(Columna.CODIGO);
            if (codigo.length() > 30) {
                lectura.errores.add(new ErrorFila(primera.numero(), codigo, "El código tiene más de 30 caracteres"));
                continue;
            }
            if (productoRepository.existsByCodigo(codigo)) {
                lectura.omitidos.add(new Omitido(primera.numero(), codigo, primera.valor(Columna.NOMBRE)));
                continue;
            }
            int erroresAntes = lectura.errores.size();
            ProductoNuevo producto = leerProducto(primera, codigo, lectura.errores);
            for (Fila fila : grupo) {
                if (fila != primera) {
                    revisarCoherencia(fila, producto, primera.numero(), lectura.errores);
                }
                leerPresentacion(fila, producto, codigosBarras, lectura.errores);
            }
            revisarPresentaciones(grupo, producto, lectura.errores);
            if (lectura.errores.size() == erroresAntes) {
                lectura.productos.add(producto);
                if (!categoriasExistentes.contains(producto.categoria.toLowerCase(Locale.ROOT))) {
                    lectura.categoriasNuevas.putIfAbsent(producto.categoria.toLowerCase(Locale.ROOT), producto.categoria);
                }
            }
        }
        lectura.errores.sort((a, b) -> Integer.compare(a.fila(), b.fila()));
        return lectura;
    }

    private static ProductoNuevo leerProducto(Fila fila, String codigo, List<ErrorFila> errores) {
        ProductoNuevo p = new ProductoNuevo(fila.numero(), codigo);
        p.nombre = obligatorio(fila, Columna.NOMBRE, 150, errores, "El nombre del producto");
        p.categoria = obligatorio(fila, Columna.CATEGORIA, 80, errores, "La categoría");
        p.marca = opcional(fila, Columna.MARCA, 80, errores);
        p.tipo = opcional(fila, Columna.TIPO, 60, errores);
        p.medida = opcional(fila, Columna.MEDIDA, 60, errores);
        p.acabado = opcional(fila, Columna.ACABADO, 60, errores);
        p.descripcion = opcional(fila, Columna.DESCRIPCION, 300, errores);
        String unidad = fila.valor(Columna.UNIDAD_BASE);
        p.unidadBase = unidadBase(unidad);
        if (p.unidadBase == null) {
            errores.add(new ErrorFila(fila.numero(), codigo, unidad == null
                    ? "Falta la unidad base (UNIDAD, KILO o METRO)"
                    : "Unidad base \"" + unidad + "\" no válida: usa UNIDAD, KILO o METRO"));
        }
        return p;
    }

    /** Las filas siguientes de un mismo codigo no pueden contradecir a la primera. */
    private static void revisarCoherencia(Fila fila, ProductoNuevo producto, int primera, List<ErrorFila> errores) {
        String nombre = fila.valor(Columna.NOMBRE);
        if (nombre != null && producto.nombre != null && !nombre.equalsIgnoreCase(producto.nombre)) {
            errores.add(new ErrorFila(fila.numero(), producto.codigo, "El código " + producto.codigo
                    + " tiene otro nombre en la fila " + primera + ". ¿Son productos distintos? Usa códigos distintos"));
        }
        UnidadBase unidad = unidadBase(fila.valor(Columna.UNIDAD_BASE));
        if (unidad != null && producto.unidadBase != null && unidad != producto.unidadBase) {
            errores.add(new ErrorFila(fila.numero(), producto.codigo, "La unidad base no coincide con la de la fila " + primera));
        }
    }

    private void leerPresentacion(Fila fila, ProductoNuevo producto, Set<String> codigosBarras, List<ErrorFila> errores) {
        int antes = errores.size();
        String nombre = obligatorio(fila, Columna.PRESENTACION, 50, errores, "El nombre de la presentación");
        BigDecimal factor = numero(fila, Columna.FACTOR, true, 3, errores);
        BigDecimal precio = numero(fila, Columna.PRECIO, true, 2, errores);
        BigDecimal costo = numero(fila, Columna.COSTO, false, 4, errores);
        String codigoBarras = opcional(fila, Columna.CODIGO_BARRAS, 50, errores);
        Boolean principal = siNo(fila, errores);
        if (factor != null && factor.signum() <= 0) {
            errores.add(new ErrorFila(fila.numero(), producto.codigo, "\"Equivale a\" debe ser mayor que 0"));
        } else if (factor != null && producto.unidadBase == UnidadBase.UNIDAD && factor.stripTrailingZeros().scale() > 0) {
            errores.add(new ErrorFila(fila.numero(), producto.codigo,
                    "Con unidad base UNIDAD, \"Equivale a\" debe ser un número entero (Ej: Caja x10 = 10)"));
        }
        if (codigoBarras != null) {
            if (!codigosBarras.add(codigoBarras)) {
                errores.add(new ErrorFila(fila.numero(), producto.codigo, "El código de barras " + codigoBarras + " está repetido en el Excel"));
            } else if (presentacionRepository.existsByCodigoBarras(codigoBarras)) {
                errores.add(new ErrorFila(fila.numero(), producto.codigo, "El código de barras " + codigoBarras + " ya lo tiene otro producto"));
            }
        }
        if (errores.size() == antes) {
            producto.presentaciones.add(new PresentacionRequest(nombre, factor, precio, codigoBarras, principal, true, null, null, null));
            if (costo != null) {
                producto.costos.put(nombre.toLowerCase(Locale.ROOT), costo);
            }
        }
    }

    private static void revisarPresentaciones(List<Fila> grupo, ProductoNuevo producto, List<ErrorFila> errores) {
        int fila = grupo.getFirst().numero();
        if (producto.presentaciones.size() > MAX_PRESENTACIONES) {
            errores.add(new ErrorFila(fila, producto.codigo, "Máximo " + MAX_PRESENTACIONES + " presentaciones por producto"));
        }
        Set<String> nombres = new HashSet<>();
        for (int i = 0; i < producto.presentaciones.size(); i++) {
            if (!nombres.add(producto.presentaciones.get(i).nombre().toLowerCase(Locale.ROOT))) {
                errores.add(new ErrorFila(grupo.get(Math.min(i, grupo.size() - 1)).numero(), producto.codigo,
                        "La presentación \"" + producto.presentaciones.get(i).nombre() + "\" está repetida"));
            }
        }
        if (producto.presentaciones.stream().filter(p -> Boolean.TRUE.equals(p.principal())).count() > 1) {
            errores.add(new ErrorFila(fila, producto.codigo, "Solo una presentación puede ser la principal (SI)"));
        }
    }

    private static String obligatorio(Fila fila, Columna columna, int maximo, List<ErrorFila> errores, String campo) {
        String valor = fila.valor(columna);
        String codigo = fila.valor(Columna.CODIGO);
        if (valor == null) {
            errores.add(new ErrorFila(fila.numero(), codigo, "Falta " + columna.titulo.replace(" *", "")));
            return null;
        }
        if (valor.length() > maximo) {
            errores.add(new ErrorFila(fila.numero(), codigo, columna.titulo.replace(" *", "") + ": máximo " + maximo + " caracteres"));
            return null;
        }
        try {
            return Validar.conLetras(valor, campo);
        } catch (ReglaNegocioException e) {
            errores.add(new ErrorFila(fila.numero(), codigo, e.getMessage()));
            return null;
        }
    }

    private static String opcional(Fila fila, Columna columna, int maximo, List<ErrorFila> errores) {
        String valor = fila.valor(columna);
        if (valor != null && valor.length() > maximo) {
            errores.add(new ErrorFila(fila.numero(), fila.valor(Columna.CODIGO),
                    columna.titulo.replace(" *", "") + ": máximo " + maximo + " caracteres"));
            return null;
        }
        return valor;
    }

    /** Acepta coma o punto decimal y "S/" delante. */
    private static BigDecimal numero(Fila fila, Columna columna, boolean obligatorio, int decimales, List<ErrorFila> errores) {
        String valor = fila.valor(columna);
        String titulo = columna.titulo.replace(" *", "");
        if (valor == null) {
            if (obligatorio) {
                errores.add(new ErrorFila(fila.numero(), fila.valor(Columna.CODIGO), "Falta " + titulo));
            }
            return null;
        }
        try {
            BigDecimal numero = new BigDecimal(valor.replace("S/", "").replace(" ", "").replace(',', '.'));
            if (numero.signum() < 0) {
                errores.add(new ErrorFila(fila.numero(), fila.valor(Columna.CODIGO), titulo + " no puede ser negativo"));
                return null;
            }
            if (numero.stripTrailingZeros().scale() > decimales) {
                errores.add(new ErrorFila(fila.numero(), fila.valor(Columna.CODIGO), titulo + ": máximo " + decimales + " decimales"));
                return null;
            }
            if (numero.compareTo(new BigDecimal("10000000")) >= 0) {
                errores.add(new ErrorFila(fila.numero(), fila.valor(Columna.CODIGO), titulo + ": el número es demasiado grande"));
                return null;
            }
            return numero;
        } catch (NumberFormatException e) {
            errores.add(new ErrorFila(fila.numero(), fila.valor(Columna.CODIGO), titulo + ": \"" + valor + "\" no es un número"));
            return null;
        }
    }

    private static Boolean siNo(Fila fila, List<ErrorFila> errores) {
        String valor = fila.valor(Columna.PRINCIPAL);
        if (valor == null) {
            return null;
        }
        return switch (normalizar(valor)) {
            case "si", "s", "x", "1", "true" -> true;
            case "no", "n", "0", "false" -> false;
            default -> {
                errores.add(new ErrorFila(fila.numero(), fila.valor(Columna.CODIGO), "Principal debe ser SI o NO"));
                yield null;
            }
        };
    }

    static UnidadBase unidadBase(String texto) {
        if (texto == null) {
            return null;
        }
        return switch (normalizar(texto)) {
            case "unidad", "unidades", "und", "un", "u", "pza", "pieza", "piezas" -> UnidadBase.UNIDAD;
            case "kilo", "kilos", "kg", "kgs", "kilogramo", "kilogramos" -> UnidadBase.KILO;
            case "metro", "metros", "m", "mt", "mts", "ml" -> UnidadBase.METRO;
            default -> null;
        };
    }

    // ---------- guardado ----------

    private void guardar(Lectura lectura) {
        Map<String, Long> categorias = new HashMap<>();
        categoriaRepository.findAll().forEach(c -> categorias.put(c.getNombre().toLowerCase(Locale.ROOT), c.getId()));
        for (String nombre : lectura.categoriasNuevas.values()) {
            Categoria categoria = new Categoria();
            categoria.setNombre(nombre);
            categorias.put(nombre.toLowerCase(Locale.ROOT), categoriaRepository.save(categoria).getId());
        }
        for (ProductoNuevo p : lectura.productos) {
            ProductoResponse creado = productoService.crear(new ProductoCrearRequest(p.codigo, p.nombre, p.descripcion,
                    p.marca, categorias.get(p.categoria.toLowerCase(Locale.ROOT)), p.unidadBase, p.presentaciones,
                    p.tipo, p.acabado, p.medida));
            if (!p.costos.isEmpty()) {
                guardarCostos(creado, p.costos);
            }
        }
        auditoria.registrar(EntidadAuditada.PRODUCTO, null, "IMPORTAR", "Importó " + lectura.productos.size()
                + " productos desde Excel" + (lectura.categoriasNuevas.isEmpty() ? ""
                : " y creó las categorías " + String.join(", ", lectura.categoriasNuevas.values())));
    }

    /** El costo de la presentacion alimenta el precio sugerido, igual que al registrar una compra. */
    private void guardarCostos(ProductoResponse creado, Map<String, BigDecimal> costos) {
        for (PresentacionResponse pr : creado.presentaciones()) {
            BigDecimal costo = costos.get(pr.nombre().toLowerCase(Locale.ROOT));
            if (costo != null) {
                Presentacion presentacion = presentacionRepository.findById(pr.id()).orElseThrow();
                presentacion.setCostoReferencia(Montos.costo(costo));
                PrecioSugerido.actualizar(presentacion);
            }
        }
    }
}
