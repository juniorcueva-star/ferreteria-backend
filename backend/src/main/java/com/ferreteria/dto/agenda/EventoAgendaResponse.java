package com.ferreteria.dto.agenda;

import com.ferreteria.entity.Cliente;
import com.ferreteria.entity.Cotizacion;
import com.ferreteria.entity.Encargo;
import com.ferreteria.entity.Venta;
import com.ferreteria.util.Montos;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Una tarea del calendario.
 *
 * @param id          id de la venta, el encargo o la cotizacion (segun el tipo)
 * @param codigo      numero de la venta (B001-000023), EN-000001 o COT-000001
 * @param descripcion que se entrega (Ej: "2 Ciento de Clavo de acero 2\""); null en cobranzas y cotizaciones
 * @param monto       cobranza: saldo por cobrar; entrega y cotizacion: total
 * @param atrasado    true si la fecha ya paso y sigue pendiente (cobranza o entrega)
 */
public record EventoAgendaResponse(TipoEventoAgenda tipo, LocalDate fecha, Long id, String codigo,
                                   String descripcion, Long clienteId, String clienteNombre, String clienteTelefono,
                                   BigDecimal monto, Long ubicacionId, String ubicacionNombre, boolean atrasado) {

    public static EventoAgendaResponse cobranza(Venta v, LocalDate hoy) {
        Cliente c = v.getCliente();
        return new EventoAgendaResponse(TipoEventoAgenda.COBRANZA, v.getFechaVencimiento(), v.getId(),
                v.getNumeroDocumento(), null, c == null ? null : c.getId(), c == null ? null : c.getNombre(),
                c == null ? null : c.getTelefono(), v.getSaldoPendiente(), v.getUbicacion().getId(),
                v.getUbicacion().getNombre(), v.getFechaVencimiento().isBefore(hoy));
    }

    public static EventoAgendaResponse entrega(Encargo e, LocalDate hoy) {
        Cliente c = e.getCliente();
        String descripcion = e.getCantidad().stripTrailingZeros().toPlainString() + " " + e.getPresentacion().getNombre()
                + " de " + e.getProducto().getNombre();
        return new EventoAgendaResponse(TipoEventoAgenda.ENTREGA, e.getFechaEntrega(), e.getId(), e.getCodigo(),
                descripcion, c == null ? null : c.getId(), c == null ? null : c.getNombre(),
                c == null ? null : c.getTelefono(), Montos.dinero(e.getCantidad().multiply(e.getPrecioUnitario())),
                e.getUbicacion().getId(), e.getUbicacion().getNombre(), e.getFechaEntrega().isBefore(hoy));
    }

    public static EventoAgendaResponse cotizacion(Cotizacion q) {
        Cliente c = q.getCliente();
        return new EventoAgendaResponse(TipoEventoAgenda.COTIZACION, q.getFechaValidez(), q.getId(), q.getCodigo(),
                null, c == null ? null : c.getId(), c == null ? null : c.getNombre(),
                c == null ? null : c.getTelefono(), q.getTotal(), q.getUbicacion().getId(),
                q.getUbicacion().getNombre(), false);
    }
}
