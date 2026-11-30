package com.ferreteria.dto.catalogo;

import java.util.List;

/**
 * Resultado de leer (y, si se confirmo, guardar) un Excel de productos.
 *
 * @param guardado         true si los productos ya se crearon; false si fue solo la vista previa o habia errores
 * @param filas            filas con datos leidas del Excel
 * @param productosNuevos  productos que se crean (o se crearon)
 * @param presentaciones   presentaciones de esos productos
 * @param categoriasNuevas categorias que no existian y se crean
 * @param omitidos         productos cuyo codigo ya existe en el sistema: no se tocan
 * @param errores          problemas por fila; con al menos uno no se guarda nada
 * @param productos        primeros productos que se crean, para revisarlos antes de confirmar
 */
public record ImportacionResponse(boolean guardado, int filas, int productosNuevos, int presentaciones,
                                  List<String> categoriasNuevas, List<Omitido> omitidos, List<ErrorFila> errores,
                                  List<ProductoLeido> productos) {

    public record Omitido(int fila, String codigo, String nombre) {
    }

    public record ErrorFila(int fila, String codigo, String mensaje) {
    }

    /** Resumen de un producto leido. Ej: presentaciones = ["Unidad S/ 0.50", "Caja x10 S/ 4.50"]. */
    public record ProductoLeido(String codigo, String nombre, String categoria, String marca, String unidadBase,
                                List<String> presentaciones) {
    }
}
