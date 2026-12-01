package com.ferreteria.dto.inventario;

import com.ferreteria.entity.Presentacion;
import com.ferreteria.entity.Producto;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;

/**
 * Presentacion que agrupa varias unidades base (Ej: Ciento = 100, Millar = 1000, Saco 50 kg = 50). Sirve para leer
 * el stock como lo cuenta el personal: "1,250 u = 1 millar, 2 cientos y 50 sueltas".
 */
public record EmpaqueResponse(String nombre, BigDecimal factor) {

    /** Presentaciones activas con factor mayor que 1, de la mas grande a la mas chica. */
    public static List<EmpaqueResponse> de(Producto producto) {
        return producto.getPresentaciones().stream()
                .filter(p -> p.isActivo() && p.getFactor().compareTo(BigDecimal.ONE) > 0)
                .sorted(Comparator.comparing(Presentacion::getFactor).reversed())
                .map(p -> new EmpaqueResponse(p.getNombre(), p.getFactor()))
                .toList();
    }
}
