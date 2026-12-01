package com.ferreteria.service;

import com.ferreteria.dto.agenda.AgendaResponse;
import com.ferreteria.dto.agenda.EventoAgendaResponse;
import com.ferreteria.exception.ReglaNegocioException;
import com.ferreteria.repository.CotizacionRepository;
import com.ferreteria.repository.EncargoRepository;
import com.ferreteria.repository.VentaRepository;
import com.ferreteria.security.AccesoUbicacionService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Calendario de cobranzas y entregas (parte 6): en un solo lugar lo que hay que cobrar (fiados que vencen), entregar
 * (encargos con fecha prometida) y llamar (cotizaciones por vencer). Solo lectura; el VENDEDOR ve su tienda.
 */
@Service
@RequiredArgsConstructor
public class AgendaService {

    /** Un mes de 6 semanas en pantalla son 42 dias; se deja margen. */
    static final int MAXIMO_DIAS = 62;
    private static final int MAXIMO_POR_TIPO = 500;
    /** Lo atrasado se busca hasta 2 anos atras (un fiado olvidado sigue siendo deuda). */
    private static final int ANOS_ATRASADOS = 2;
    private static final int MAXIMO_ATRASADOS = 100;

    private final VentaRepository ventaRepository;
    private final EncargoRepository encargoRepository;
    private final CotizacionRepository cotizacionRepository;
    private final AccesoUbicacionService accesoUbicacion;
    private final Calendario calendario;

    @Transactional(readOnly = true)
    public AgendaResponse consultar(LocalDate desde, LocalDate hasta, Long ubicacionId) {
        LocalDate hoy = calendario.hoy();
        LocalDate inicio = desde != null ? desde : hoy.withDayOfMonth(1);
        LocalDate fin = hasta != null ? hasta : inicio.plusMonths(1).minusDays(1);
        calendario.validarRango(inicio, fin);
        if (ChronoUnit.DAYS.between(inicio, fin) + 1 > MAXIMO_DIAS) {
            throw new ReglaNegocioException("El calendario muestra como maximo " + MAXIMO_DIAS + " dias");
        }
        Long ubicacion = accesoUbicacion.ubicacionParaConsultar(ubicacionId);
        Pageable limite = PageRequest.of(0, MAXIMO_POR_TIPO);

        List<EventoAgendaResponse> eventos = new ArrayList<>();
        ventaRepository.fiadosQueVencen(inicio, fin, ubicacion, limite)
                .forEach(v -> eventos.add(EventoAgendaResponse.cobranza(v, hoy)));
        encargoRepository.pendientesPorEntregar(inicio, fin, ubicacion, limite)
                .forEach(e -> eventos.add(EventoAgendaResponse.entrega(e, hoy)));
        // Una cotizacion ya vencida no se puede cerrar: solo se muestran las que vencen desde hoy
        LocalDate desdeCotizacion = inicio.isBefore(hoy) ? hoy : inicio;
        if (!desdeCotizacion.isAfter(fin)) {
            cotizacionRepository.porVencer(desdeCotizacion, fin, ubicacion, limite)
                    .forEach(c -> eventos.add(EventoAgendaResponse.cotizacion(c)));
        }
        eventos.sort(Comparator.comparing(EventoAgendaResponse::fecha)
                .thenComparing(EventoAgendaResponse::tipo).thenComparing(EventoAgendaResponse::id));

        LocalDate ayer = hoy.minusDays(1);
        LocalDate antes = hoy.minusYears(ANOS_ATRASADOS);
        Pageable limiteAtrasados = PageRequest.of(0, MAXIMO_ATRASADOS);
        List<EventoAgendaResponse> atrasados = new ArrayList<>();
        ventaRepository.fiadosQueVencen(antes, ayer, ubicacion, limiteAtrasados)
                .forEach(v -> atrasados.add(EventoAgendaResponse.cobranza(v, hoy)));
        encargoRepository.pendientesPorEntregar(antes, ayer, ubicacion, limiteAtrasados)
                .forEach(e -> atrasados.add(EventoAgendaResponse.entrega(e, hoy)));
        atrasados.sort(Comparator.comparing(EventoAgendaResponse::fecha).thenComparing(EventoAgendaResponse::id));

        return new AgendaResponse(inicio, fin, hoy, eventos, atrasados,
                ventaRepository.contarFiadosSinVencimiento(ubicacion),
                encargoRepository.contarPendientesSinFecha(ubicacion));
    }
}
