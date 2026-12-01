package com.ferreteria.controller;

import com.ferreteria.dto.agenda.AgendaResponse;
import com.ferreteria.service.AgendaService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@Tag(name = "24. Calendario", description = "Cobranzas de fiados, entregas de encargos y cotizaciones por vencer. "
        + "ADMIN y VENDEDOR (el vendedor solo su tienda)")
@RestController
@RequestMapping("/api/calendario")
@RequiredArgsConstructor
public class AgendaController {

    private final AgendaService agendaService;

    @Operation(summary = "Calendario", description = "Tareas entre desde y hasta (por defecto el mes actual, maximo "
            + "62 dias), lo atrasado de antes de hoy y cuantos fiados y encargos no tienen fecha")
    @GetMapping
    public AgendaResponse consultar(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @RequestParam(required = false) Long ubicacionId) {
        return agendaService.consultar(desde, hasta, ubicacionId);
    }
}
