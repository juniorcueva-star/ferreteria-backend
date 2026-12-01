package com.ferreteria.dto.agenda;

/** Que hay que hacer ese dia. */
public enum TipoEventoAgenda {
    /** Cobrar un fiado que vence */
    COBRANZA,
    /** Entregar un encargo prometido */
    ENTREGA,
    /** Llamar al cliente antes de que venza su cotizacion */
    COTIZACION
}
