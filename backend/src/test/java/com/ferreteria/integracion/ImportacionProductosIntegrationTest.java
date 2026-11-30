package com.ferreteria.integracion;

import com.ferreteria.entity.Presentacion;
import com.ferreteria.entity.Producto;
import com.ferreteria.entity.enums.UnidadBase;
import com.ferreteria.repository.CategoriaRepository;
import com.ferreteria.repository.ProductoRepository;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Carga masiva de productos con la plantilla de Excel: vista previa, errores por fila y guardado todo o nada. */
class ImportacionProductosIntegrationTest extends IntegracionTestBase {

    private static final List<String> TITULOS = List.of("Código *", "Nombre *", "Categoría *", "Marca", "Unidad base *",
            "Tipo", "Medida", "Acabado", "Descripción", "Presentación *", "Equivale a *", "Precio venta S/ *", "Costo S/",
            "Código de barras", "Principal", "Observaciones");

    @Autowired private ProductoRepository productoRepository;
    @Autowired private CategoriaRepository categoriaRepository;
    @Autowired private TransactionTemplate transaccion;
    @Autowired private JdbcTemplate jdbc;

    private String admin;

    @BeforeEach
    void preparar() {
        borrarCategoriasDePrueba();
        admin = datos.token(datos.admin);
    }

    /** Las categorias no se borran entre pruebas: se quitan las que crea esta clase para no descuadrar a las demas. */
    @AfterEach
    void limpiar() {
        datos.reiniciar();
        borrarCategoriasDePrueba();
    }

    private void borrarCategoriasDePrueba() {
        jdbc.update("DELETE FROM categoria WHERE lower(nombre) IN ('alambres', 'cables de acero', 'cables de vista previa', 'arandelas')");
    }

    @Test
    @DisplayName("La plantilla trae las hojas Productos, Ejemplo, Instrucciones y Listas; solo la descarga el ADMIN")
    void plantilla() throws Exception {
        byte[] archivo = getCon(admin, "/api/productos/importacion/plantilla").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        try (Workbook libro = new XSSFWorkbook(new ByteArrayInputStream(archivo))) {
            assertThat(Arrays.asList(libro.getSheetName(0), libro.getSheetName(1), libro.getSheetName(2), libro.getSheetName(3)))
                    .containsExactly("Productos", "Ejemplo", "Instrucciones", "Listas");
            assertThat(libro.getSheet("Productos").getRow(0).getCell(0).getStringCellValue()).isEqualTo("Código *");
            assertThat(libro.getSheet("Listas").getRow(1).getCell(0).getStringCellValue()).isEqualTo("UNIDAD");
        }
        getCon(datos.token(datos.vendedor1), "/api/productos/importacion/plantilla").andExpect(status().isForbidden());
        subir(datos.token(datos.almacenero), excel(fila("X-1", "Perno", "Pernos", "UNIDAD", "Unidad", "1", "0.50")), false)
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("La vista previa agrupa las filas por codigo, cuenta categorias nuevas y no guarda nada")
    void vistaPrevia() throws Exception {
        long antes = productoRepository.count();
        subir(admin, excel(
                fila("06100140012", "Remache pop de aluminio 1/4 x 1/2", "Remaches pop", "UNIDAD", "Unidad", "1", "0.15"),
                fila("06100140012", "Remache pop de aluminio 1/4 x 1/2", "Remaches pop", "UNIDAD", "Ciento", "100", "12.00"),
                fila("CAB-14", "Cable de acero 6x19 1/4", "Cables de vista previa", "METRO", "Metro", "1", "3.50"),
                fila("CAB-14", null, null, null, "Carrete 200 m", "200", "600")), false)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.guardado").value(false))
                .andExpect(jsonPath("$.filas").value(4))
                .andExpect(jsonPath("$.productosNuevos").value(2))
                .andExpect(jsonPath("$.presentaciones").value(4))
                .andExpect(jsonPath("$.categoriasNuevas[0]").value("Cables de vista previa"))
                .andExpect(jsonPath("$.errores").isEmpty())
                .andExpect(jsonPath("$.productos[1].presentaciones[1]").value("Carrete 200 m S/ 600.00"));
        assertThat(productoRepository.count()).isEqualTo(antes);
    }

    @Test
    @DisplayName("Al confirmar crea la categoria y los productos con sus presentaciones, principal y costo")
    void confirmar() throws Exception {
        List<String> remacheUnidad = fila("06100140012", "Remache pop de aluminio 1/4 x 1/2", "Remaches pop", "UNIDAD", "Unidad", "1", "0.15");
        remacheUnidad.set(3, "WUSTER");
        remacheUnidad.set(12, "0.08");
        List<String> remacheCiento = fila("06100140012", "Remache pop de aluminio 1/4 x 1/2", "Remaches pop", "UNIDAD", "Ciento", "100", "12,00");
        remacheCiento.set(14, "SI");
        subir(admin, excel(remacheUnidad, remacheCiento,
                fila("ALA-16", "Alambre negro recocido 16", "Alambres", "kg", "Medio kilo", "0.5", "3.50")), true)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.guardado").value(true))
                .andExpect(jsonPath("$.productosNuevos").value(2));

        transaccion.executeWithoutResult(t -> {
            Producto remache = buscar("06100140012");
            assertThat(remache.getMarca()).isEqualTo("WUSTER");
            assertThat(remache.getCategoria().getNombre()).isEqualTo("Remaches pop");
            Presentacion unidad = presentacion(remache, "Unidad");
            Presentacion ciento = presentacion(remache, "Ciento");
            assertThat(ciento.isPrincipal()).isTrue();
            assertThat(unidad.isPrincipal()).isFalse();
            assertThat(ciento.getFactor()).isEqualByComparingTo("100");
            assertThat(ciento.getPrecioVenta()).isEqualByComparingTo("12.00");
            assertThat(unidad.getCostoReferencia()).isEqualByComparingTo("0.08");
            assertThat(unidad.getPrecioSugerido()).isNotNull();

            Producto alambre = buscar("ALA-16");
            assertThat(alambre.getUnidadBase()).isEqualTo(UnidadBase.KILO);
            assertThat(alambre.getCategoria().getNombre()).isEqualTo("Alambres");
            assertThat(presentacion(alambre, "Medio kilo").getDecimales()).isEqualTo(3);
        });
        assertThat(categoriaRepository.existsByNombreIgnoreCase("Alambres")).isTrue();
    }

    @Test
    @DisplayName("Con errores muestra la fila y el motivo, y aunque se confirme no guarda nada")
    void errores() throws Exception {
        Producto existente = datos.producto("PER-EXISTE", UnidadBase.UNIDAD, "0.50");
        String barrasOcupado = "775000111";
        transaccion.executeWithoutResult(t -> {
            Presentacion p = productoRepository.findById(existente.getId()).orElseThrow().getPresentaciones().getFirst();
            p.setCodigoBarras(barrasOcupado);
        });
        List<String> conBarras = fila("OK-2", "Tuerca hexagonal 1/2", "Tuercas", "UNIDAD", "Unidad", "1", "0.30");
        conBarras.set(13, barrasOcupado);
        long antes = productoRepository.count();

        MvcResult resultado = subir(admin, excel(
                fila("OK-1", "Arandela plana 1/2", "Arandelas", "UNIDAD", "Unidad", "1", "0.10"),
                fila("MAL-1", "Broca 1/4", "Brocas", "CAJA", "Unidad", "1", "2.00"),
                fila("MAL-2", "Broca 3/8", "Brocas", "UNIDAD", "Media caja", "2.5", "5.00"),
                fila("MAL-3", "Broca 1/2", "Brocas", "UNIDAD", "Unidad", "1", "cinco"),
                fila("MAL-3", "Broca 5/8", "Brocas", "UNIDAD", "Caja", "5", "20.00"),
                fila("MAL-4", "Disco de corte", "Discos", "UNIDAD", "Unidad", "1", "4.00"),
                fila("MAL-4", "Disco de corte", "Discos", "UNIDAD", "unidad", "1", "4.00"),
                fila("PER-EXISTE", "Perno que ya existe", "Pernos", "UNIDAD", "Unidad", "1", "0.50"),
                conBarras,
                fila(null, "Sin codigo", "Pernos", "UNIDAD", "Unidad", "1", "1")), true)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.guardado").value(false))
                .andExpect(jsonPath("$.omitidos[0].codigo").value("PER-EXISTE"))
                .andReturn();

        List<Map<String, Object>> errores = leer(resultado, "$.errores");
        assertThat(errores).extracting(e -> e.get("fila") + " " + e.get("mensaje")).containsExactly(
                "3 Unidad base \"CAJA\" no válida: usa UNIDAD, KILO o METRO",
                "4 Con unidad base UNIDAD, \"Equivale a\" debe ser un número entero (Ej: Caja x10 = 10)",
                "5 Precio venta S/: \"cinco\" no es un número",
                "6 El código MAL-3 tiene otro nombre en la fila 5. ¿Son productos distintos? Usa códigos distintos",
                "8 La presentación \"unidad\" está repetida",
                "10 El código de barras 775000111 ya lo tiene otro producto",
                "11 Falta el código");
        assertThat(productoRepository.count()).isEqualTo(antes);
        assertThat(categoriaRepository.existsByNombreIgnoreCase("Arandelas")).isFalse();
    }

    @Test
    @DisplayName("El ejemplo de la plantilla se puede importar tal cual, y un archivo que no es Excel se rechaza")
    void ejemploDeLaPlantilla() throws Exception {
        byte[] plantilla = getCon(admin, "/api/productos/importacion/plantilla").andReturn().getResponse().getContentAsByteArray();
        byte[] conEjemplo;
        try (Workbook libro = new XSSFWorkbook(new ByteArrayInputStream(plantilla)); ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            Sheet ejemplo = libro.getSheet("Ejemplo");
            Sheet productos = libro.getSheet("Productos");
            for (int r = 1; r <= ejemplo.getLastRowNum(); r++) {
                Row origen = ejemplo.getRow(r);
                Row destino = productos.createRow(r);
                origen.forEach(c -> destino.createCell(c.getColumnIndex()).setCellValue(c.getStringCellValue()));
            }
            libro.write(salida);
            conEjemplo = salida.toByteArray();
        }
        subir(admin, conEjemplo, true)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.guardado").value(true))
                .andExpect(jsonPath("$.productosNuevos").value(3))
                .andExpect(jsonPath("$.presentaciones").value(6));
        transaccion.executeWithoutResult(t ->
                assertThat(presentacion(buscar("CAB-6X19-14"), "Carrete 200 m").getFactor()).isEqualByComparingTo(new BigDecimal("200")));

        subir(admin, "no soy un excel".getBytes(), false)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.mensaje").value("El archivo no es un Excel válido (.xlsx). Usa la plantilla del sistema"));
    }

    // ---------- ayudas ----------

    /** Fila con los campos principales; las demas columnas quedan vacias (null = celda vacia). */
    private static List<String> fila(String codigo, String nombre, String categoria, String unidad, String presentacion,
                                     String factor, String precio) {
        List<String> fila = new ArrayList<>(java.util.Collections.nCopies(TITULOS.size(), (String) null));
        fila.set(0, codigo);
        fila.set(1, nombre);
        fila.set(2, categoria);
        fila.set(4, unidad);
        fila.set(9, presentacion);
        fila.set(10, factor);
        fila.set(11, precio);
        return fila;
    }

    @SafeVarargs
    private static byte[] excel(List<String>... filas) throws Exception {
        try (Workbook libro = new XSSFWorkbook(); ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            Sheet hoja = libro.createSheet("Productos");
            Row titulos = hoja.createRow(0);
            for (int c = 0; c < TITULOS.size(); c++) {
                titulos.createCell(c).setCellValue(TITULOS.get(c));
            }
            for (int f = 0; f < filas.length; f++) {
                Row fila = hoja.createRow(f + 1);
                for (int c = 0; c < filas[f].size(); c++) {
                    String valor = filas[f].get(c);
                    if (valor == null) {
                        continue;
                    }
                    // Factor y precio como numeros reales de Excel cuando se puede (asi los escribe la gente)
                    if ((c == 10 || c == 11) && valor.matches("[0-9.]+")) {
                        fila.createCell(c).setCellValue(Double.parseDouble(valor));
                    } else {
                        fila.createCell(c).setCellValue(valor);
                    }
                }
            }
            libro.write(salida);
            return salida.toByteArray();
        }
    }

    private org.springframework.test.web.servlet.ResultActions subir(String token, byte[] contenido, boolean confirmar) throws Exception {
        MockMultipartFile archivo = new MockMultipartFile("archivo", "productos.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", contenido);
        return mockMvc.perform(multipart("/api/productos/importacion").file(archivo)
                .param("confirmar", String.valueOf(confirmar))
                .header("Authorization", "Bearer " + token));
    }

    private Producto buscar(String codigo) {
        return productoRepository.findAll().stream().filter(p -> p.getCodigo().equals(codigo)).findFirst().orElseThrow();
    }

    private static Presentacion presentacion(Producto producto, String nombre) {
        return producto.getPresentaciones().stream().filter(p -> p.getNombre().equals(nombre)).findFirst().orElseThrow();
    }
}
