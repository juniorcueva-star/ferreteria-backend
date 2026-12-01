package com.ferreteria.dto.encargos;

import java.time.LocalDate;

/**
 * Nuevo dia de entrega de un encargo pendiente (Ej: el proveedor se atraso). null = sin fecha acordada.
 */
public record FechaEntregaRequest(LocalDate fechaEntrega) {
}
