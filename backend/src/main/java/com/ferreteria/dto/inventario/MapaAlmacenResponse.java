package com.ferreteria.dto.inventario;

import com.ferreteria.entity.enums.PasilloAlmacen;
import com.ferreteria.entity.enums.UnidadBase;

import java.math.BigDecimal;
import java.util.List;

/**
 * Productos ubicados en el mapa de una ubicacion (almacen o tienda), ordenados por pasillo, estante y nivel.
 *
 * @param estantes estantes por pasillo (1 = el mas cerca de la entrada)
 * @param niveles  niveles por estante (1 = abajo, 3 = arriba)
 */
public record MapaAlmacenResponse(Long ubicacionId, String ubicacionNombre, List<PasilloAlmacen> pasillos, int estantes,
                                  int niveles, List<Lugar> productos) {

    public record Lugar(Long productoId, String codigo, String nombre, UnidadBase unidadBase, BigDecimal cantidad,
                        PasilloAlmacen pasillo, int estante, int nivel, String imagenUrl) {
    }
}
