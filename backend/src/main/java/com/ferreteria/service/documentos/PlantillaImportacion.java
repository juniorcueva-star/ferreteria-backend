package com.ferreteria.service.documentos;

import com.ferreteria.exception.ApiException;
import com.ferreteria.exception.CodigoError;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataValidation;
import org.apache.poi.ss.usermodel.DataValidationHelper;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

/**
 * Plantilla de Excel para cargar productos: una fila por cada forma de venta (presentacion). Las filas con el mismo
 * codigo son el mismo producto. Trae una hoja de instrucciones, un ejemplo y las listas de valores validos.
 */
public final class PlantillaImportacion {

    /** Columnas de la hoja "Productos", en orden. Las marcadas con * son obligatorias. */
    public enum Columna {
        CODIGO("Código *", 16, true),
        NOMBRE("Nombre *", 40, false),
        CATEGORIA("Categoría *", 20, false),
        MARCA("Marca", 14, false),
        UNIDAD_BASE("Unidad base *", 14, false),
        TIPO("Tipo", 16, false),
        MEDIDA("Medida", 16, false),
        ACABADO("Acabado", 14, false),
        DESCRIPCION("Descripción", 30, false),
        PRESENTACION("Presentación *", 18, false),
        FACTOR("Equivale a *", 12, false),
        PRECIO("Precio venta S/ *", 15, false),
        COSTO("Costo S/", 12, false),
        CODIGO_BARRAS("Código de barras", 18, true),
        PRINCIPAL("Principal", 10, false),
        OBSERVACIONES("Observaciones", 36, false);

        public final String titulo;
        public final int ancho;
        /** Se guarda como texto para no perder ceros a la izquierda (Ej: 06100140012). */
        public final boolean texto;

        Columna(String titulo, int ancho, boolean texto) {
            this.titulo = titulo;
            this.ancho = ancho;
            this.texto = texto;
        }
    }

    public static final String HOJA_PRODUCTOS = "Productos";
    public static final int MAX_FILAS = 5000;

    private static final List<List<String>> EJEMPLO = List.of(
            List.of("PER-HEX-38-2", "Perno hexagonal 3/8 x 2\"", "Pernos", "VARIADO", "UNIDAD", "Hexagonal", "3/8 x 2\"",
                    "Zincado", "", "Unidad", "1", "0.80", "0.45", "", "SI", "Se vende suelto o por ciento"),
            List.of("PER-HEX-38-2", "Perno hexagonal 3/8 x 2\"", "Pernos", "VARIADO", "UNIDAD", "Hexagonal", "3/8 x 2\"",
                    "Zincado", "", "Ciento", "100", "70.00", "", "", "NO", ""),
            List.of("CAB-6X19-14", "Cable de acero 6x19 1/4\"", "Cables de acero", "TORAN", "METRO", "6x19 FC", "1/4\"",
                    "Negro", "", "Metro", "1", "3.50", "", "", "SI", "Stock en metros"),
            List.of("CAB-6X19-14", "Cable de acero 6x19 1/4\"", "Cables de acero", "TORAN", "METRO", "6x19 FC", "1/4\"",
                    "Negro", "", "Carrete 200 m", "200", "600.00", "", "", "NO", ""),
            List.of("ALA-BWG-16", "Alambre negro recocido N° 16", "Alambres", "VARIADO", "KILO", "Recocido", "BWG 16",
                    "Negro", "", "Kilo", "1", "6.50", "", "", "SI", ""),
            List.of("ALA-BWG-16", "Alambre negro recocido N° 16", "Alambres", "VARIADO", "KILO", "Recocido", "BWG 16",
                    "Negro", "", "Medio kilo", "0.5", "3.50", "", "", "NO", "En kilos y metros se aceptan decimales"));

    private static final List<String> INSTRUCCIONES = List.of(
            "CÓMO LLENAR LA PLANTILLA",
            "",
            "1. Escribe los productos en la hoja \"Productos\", desde la fila 2. Una fila por cada forma de venta (presentación).",
            "2. Si un producto se vende de varias formas (unidad, ciento, caja...), repite el mismo Código en varias filas.",
            "   Los datos del producto (nombre, categoría, marca...) se toman de la primera fila de ese código.",
            "3. Unidad base: cómo se cuenta el stock. UNIDAD (piezas), KILO o METRO.",
            "4. Equivale a: cuántas unidades base trae esa presentación. Unidad = 1, Ciento = 100, Caja x10 = 10, Rollo 200 m = 200.",
            "   Con unidad base UNIDAD debe ser un número entero; con KILO o METRO acepta decimales (Medio kilo = 0.5).",
            "5. Precio venta: en soles, con IGV incluido. Costo: opcional, sirve para el precio sugerido.",
            "6. Principal: SI en la forma de venta que se muestra primero (una por producto). Si ninguna dice SI, se usa la primera.",
            "7. Si la categoría no existe, el sistema la crea. Si el código ya existe en el sistema, ese producto se omite (no se cambia).",
            "8. La columna Observaciones es solo para ustedes: no se importa.",
            "",
            "Al subir el archivo, el sistema primero muestra una vista previa con los errores por fila. Nada se guarda hasta confirmar.",
            "Mira la hoja \"Ejemplo\" y la hoja \"Listas\" con las presentaciones más usadas.");

    private PlantillaImportacion() {
    }

    /**
     * @param presentaciones presentaciones sugeridas como "Nombre|factor" (Ej: "Ciento|100"; sin factor si depende)
     * @param categorias     categorias existentes
     */
    public static byte[] generar(List<String> presentaciones, List<String> categorias) {
        try (XSSFWorkbook libro = new XSSFWorkbook(); ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            CellStyle encabezado = encabezado(libro);
            CellStyle texto = libro.createCellStyle();
            texto.setDataFormat(libro.createDataFormat().getFormat("@"));

            Sheet productos = libro.createSheet(HOJA_PRODUCTOS);
            titulos(productos, encabezado, texto);
            listas(productos, MAX_FILAS);

            Sheet ejemplo = libro.createSheet("Ejemplo");
            titulos(ejemplo, encabezado, texto);
            for (int f = 0; f < EJEMPLO.size(); f++) {
                Row fila = ejemplo.createRow(f + 1);
                for (int c = 0; c < EJEMPLO.get(f).size(); c++) {
                    fila.createCell(c).setCellValue(EJEMPLO.get(f).get(c));
                }
            }

            Sheet instrucciones = libro.createSheet("Instrucciones");
            instrucciones.setColumnWidth(0, 120 * 256);
            for (int i = 0; i < INSTRUCCIONES.size(); i++) {
                Cell celda = instrucciones.createRow(i).createCell(0);
                celda.setCellValue(INSTRUCCIONES.get(i));
                if (i == 0) {
                    celda.setCellStyle(encabezado);
                }
            }

            Sheet listas = libro.createSheet("Listas");
            String[] titulosListas = {"Unidad base", "Presentación", "Equivale a", "Categorías existentes"};
            Row filaTitulos = listas.createRow(0);
            for (int c = 0; c < titulosListas.length; c++) {
                filaTitulos.createCell(c).setCellValue(titulosListas[c]);
                filaTitulos.getCell(c).setCellStyle(encabezado);
                listas.setColumnWidth(c, 22 * 256);
            }
            List<String> unidades = List.of("UNIDAD", "KILO", "METRO");
            int total = Math.max(Math.max(unidades.size(), presentaciones.size()), categorias.size());
            for (int i = 0; i < total; i++) {
                Row fila = listas.createRow(i + 1);
                if (i < unidades.size()) {
                    fila.createCell(0).setCellValue(unidades.get(i));
                }
                if (i < presentaciones.size()) {
                    String[] partes = presentaciones.get(i).split("\\|", -1);
                    fila.createCell(1).setCellValue(partes[0]);
                    fila.createCell(2).setCellValue(partes.length > 1 && !partes[1].isBlank() ? partes[1] : "Según el producto");
                }
                if (i < categorias.size()) {
                    fila.createCell(3).setCellValue(categorias.get(i));
                }
            }
            libro.setActiveSheet(0);
            libro.write(salida);
            return salida.toByteArray();
        } catch (IOException e) {
            throw new ApiException(CodigoError.ERROR_INTERNO, "No se pudo generar la plantilla");
        }
    }

    private static void titulos(Sheet hoja, CellStyle encabezado, CellStyle texto) {
        Row fila = hoja.createRow(0);
        for (Columna columna : Columna.values()) {
            Cell celda = fila.createCell(columna.ordinal());
            celda.setCellValue(columna.titulo);
            celda.setCellStyle(encabezado);
            hoja.setColumnWidth(columna.ordinal(), columna.ancho * 256);
            if (columna.texto) {
                hoja.setDefaultColumnStyle(columna.ordinal(), texto);
            }
        }
        hoja.createFreezePane(0, 1);
    }

    /** Listas desplegables para Unidad base y Principal. */
    private static void listas(Sheet hoja, int filas) {
        DataValidationHelper ayuda = hoja.getDataValidationHelper();
        agregarLista(hoja, ayuda, Columna.UNIDAD_BASE.ordinal(), filas, "UNIDAD", "KILO", "METRO");
        agregarLista(hoja, ayuda, Columna.PRINCIPAL.ordinal(), filas, "SI", "NO");
    }

    private static void agregarLista(Sheet hoja, DataValidationHelper ayuda, int columna, int filas, String... valores) {
        DataValidation validacion = ayuda.createValidation(ayuda.createExplicitListConstraint(valores),
                new CellRangeAddressList(1, filas, columna, columna));
        validacion.setShowErrorBox(true);
        hoja.addValidationData(validacion);
    }

    private static CellStyle encabezado(XSSFWorkbook libro) {
        Font negrita = libro.createFont();
        negrita.setBold(true);
        XSSFCellStyle estilo = libro.createCellStyle();
        estilo.setFont(negrita);
        estilo.setFillForegroundColor(new XSSFColor(new byte[]{(byte) 245, (byte) 196, 0}, null));
        estilo.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        estilo.setBorderBottom(BorderStyle.THIN);
        return estilo;
    }
}
