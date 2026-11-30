package com.ferreteria.dto.inventario;

import com.ferreteria.entity.enums.PasilloAlmacen;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Donde esta un producto dentro de una ubicacion. Dos formas:
 * <ul>
 *   <li>En el mapa: pasillo, estante y nivel (los tres juntos). El texto se arma solo: "Pasillo Rojo, estante 3, arriba".</li>
 *   <li>Solo texto libre (Ej: "Vitrina del mostrador"): ubicacionFisica, sin pasillo; el producto no sale en el mapa.</li>
 * </ul>
 * Sin pasillo y con texto vacio se quita la ubicacion.
 *
 * @param estante 1 = el estante mas cerca de la entrada del pasillo
 * @param nivel   1 = abajo, 2 = al medio, 3 = arriba
 */
public record UbicacionFisicaRequest(@NotNull Long productoId, Long ubicacionId,
                                     @Size(max = 40) String ubicacionFisica,
                                     PasilloAlmacen pasillo,
                                     @Min(1) @Max(PasilloAlmacen.ESTANTES) Integer estante,
                                     @Min(1) @Max(PasilloAlmacen.NIVELES) Integer nivel) {

    /** Compatibilidad: solo el texto libre. */
    public UbicacionFisicaRequest(Long productoId, Long ubicacionId, String ubicacionFisica) {
        this(productoId, ubicacionId, ubicacionFisica, null, null, null);
    }
}
