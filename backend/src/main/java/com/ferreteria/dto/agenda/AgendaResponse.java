package com.ferreteria.dto.agenda;

import java.time.LocalDate;
import java.util.List;

/**
 * Calendario de cobranzas y entregas entre dos fechas.
 *
 * @param hoy                 fecha de hoy en la zona de la empresa (para marcar el dia actual)
 * @param eventos             cobranzas, entregas y cotizaciones del rango, por fecha
 * @param atrasados           cobranzas vencidas y entregas atrasadas de antes de hoy (sin importar el rango)
 * @param cobranzasSinFecha   fiados con saldo sin fecha de vencimiento (no se pueden poner en un dia)
 * @param entregasSinFecha    encargos pendientes sin fecha de entrega
 */
public record AgendaResponse(LocalDate desde, LocalDate hasta, LocalDate hoy, List<EventoAgendaResponse> eventos,
                             List<EventoAgendaResponse> atrasados, long cobranzasSinFecha, long entregasSinFecha) {
}
