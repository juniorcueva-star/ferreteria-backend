package com.ferreteria.integracion;

import com.ferreteria.entity.Cliente;
import com.ferreteria.entity.Producto;
import com.ferreteria.entity.enums.TipoDocumentoIdentidad;
import com.ferreteria.entity.enums.UnidadBase;
import com.ferreteria.repository.ClienteRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Parte 6: calendario de cobranzas (fiados que vencen), entregas (encargos con fecha) y cotizaciones por vencer.
 */
class AgendaIntegrationTest extends IntegracionTestBase {

    @Autowired private ClienteRepository clienteRepository;
    @Autowired private JdbcTemplate jdbcTemplate;

    private Producto cemento;
    private Cliente carlos;
    private String vendedor1;
    private String vendedor2;
    private LocalDate hoy;

    @BeforeEach
    void preparar() throws Exception {
        cemento = datos.producto("CEM-AG", UnidadBase.UNIDAD, "30.00", "Paquete", "10", "290.00");
        cargarStock(cemento, datos.tienda1, 100);
        cargarStock(cemento, datos.tienda2, 100);
        carlos = new Cliente();
        carlos.setNombre("Carlos Rojas");
        carlos.setTipoDocumento(TipoDocumentoIdentidad.DNI);
        carlos.setNumeroDocumento("33333333");
        carlos.setTelefono("987654321");
        carlos = clienteRepository.save(carlos);
        vendedor1 = datos.token(datos.vendedor1);
        vendedor2 = datos.token(datos.vendedor2);
        postCon(vendedor1, "/api/cajas/abrir", Map.of("montoApertura", 0)).andExpect(status().isCreated());
        postCon(vendedor2, "/api/cajas/abrir", Map.of("montoApertura", 0)).andExpect(status().isCreated());
        hoy = hoyLima();
    }

    private Long fiar(String token, int bolsas, LocalDate vencimiento) throws Exception {
        Map<String, Object> venta = new HashMap<>(Map.of("condicion", "CREDITO", "clienteId", carlos.getId(),
                "detalles", List.of(Map.of("presentacionId", datos.presentacionId(cemento, 0), "cantidad", bolsas))));
        if (vencimiento != null) {
            venta.put("fechaVencimiento", vencimiento.toString());
        }
        return leerId(postCon(token, "/api/ventas", venta).andExpect(status().isCreated()).andReturn(), "$.id");
    }

    private Long encargar(String token, LocalDate entrega) throws Exception {
        Map<String, Object> encargo = new HashMap<>(Map.of("presentacionId", datos.presentacionId(cemento, 1),
                "cantidad", 2, "precioUnitario", 300, "clienteId", carlos.getId()));
        if (entrega != null) {
            encargo.put("fechaEntrega", entrega.toString());
        }
        return leerId(postCon(token, "/api/encargos", encargo).andExpect(status().isCreated()).andReturn(), "$.id");
    }

    private String rango() {
        return "/api/calendario?desde=" + hoy + "&hasta=" + hoy.plusDays(30);
    }

    @Test
    @DisplayName("Junta por fecha el fiado que vence, el encargo prometido y la cotizacion por vencer")
    void juntaLasTresTareas() throws Exception {
        Long venta = fiar(vendedor1, 3, hoy.plusDays(5));
        Long encargo = encargar(vendedor1, hoy.plusDays(2));
        postCon(vendedor1, "/api/cotizaciones", Map.of("clienteId", carlos.getId(), "diasValidez", 9,
                "detalles", List.of(Map.of("presentacionId", datos.presentacionId(cemento, 0), "cantidad", 1))))
                .andExpect(status().isCreated());

        getCon(vendedor1, rango())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hoy").value(hoy.toString()))
                .andExpect(jsonPath("$.eventos.length()").value(3))
                .andExpect(jsonPath("$.eventos[0].tipo").value("ENTREGA"))
                .andExpect(jsonPath("$.eventos[0].id").value(encargo))
                .andExpect(jsonPath("$.eventos[0].fecha").value(hoy.plusDays(2).toString()))
                .andExpect(jsonPath("$.eventos[0].descripcion").value("2 Paquete de Producto CEM-AG"))
                .andExpect(jsonPath("$.eventos[0].monto").value(600.00))
                .andExpect(jsonPath("$.eventos[1].tipo").value("COBRANZA"))
                .andExpect(jsonPath("$.eventos[1].id").value(venta))
                .andExpect(jsonPath("$.eventos[1].monto").value(90.00))
                .andExpect(jsonPath("$.eventos[1].clienteNombre").value("Carlos Rojas"))
                .andExpect(jsonPath("$.eventos[1].clienteTelefono").value("987654321"))
                .andExpect(jsonPath("$.eventos[1].atrasado").value(false))
                .andExpect(jsonPath("$.eventos[2].tipo").value("COTIZACION"))
                .andExpect(jsonPath("$.eventos[2].codigo").value(containsString("COT-")))
                .andExpect(jsonPath("$.atrasados.length()").value(0))
                .andExpect(jsonPath("$.cobranzasSinFecha").value(0))
                .andExpect(jsonPath("$.entregasSinFecha").value(0));
    }

    @Test
    @DisplayName("Lo pagado o entregado sale; lo vencido va a atrasados y se cuenta lo que no tiene fecha")
    void atrasadosYSinFecha() throws Exception {
        Long pagada = fiar(vendedor1, 1, hoy.plusDays(3));
        postCon(vendedor1, "/api/fiado/ventas/{id}/abonos", Map.of("pagos",
                List.of(Map.of("metodoPago", "EFECTIVO", "monto", 30))), pagada).andExpect(status().isCreated());
        Long vencida = fiar(vendedor1, 2, hoy);
        jdbcTemplate.update("update venta set fecha_vencimiento = ? where id = ?", hoy.minusDays(4), vencida);
        Long atrasado = encargar(vendedor1, hoy);
        jdbcTemplate.update("update encargo set fecha_entrega = ? where id = ?", hoy.minusDays(1), atrasado);
        fiar(vendedor1, 1, null);
        encargar(vendedor1, null);
        Long cotizacion = leerId(postCon(vendedor1, "/api/cotizaciones", Map.of("diasValidez", 1,
                "detalles", List.of(Map.of("presentacionId", datos.presentacionId(cemento, 0), "cantidad", 1))))
                .andExpect(status().isCreated()).andReturn(), "$.id");
        jdbcTemplate.update("update cotizacion set fecha_validez = ? where id = ?", hoy.minusDays(2), cotizacion);

        // Mirando desde antes de hoy: el fiado vencido sale en su dia; la cotizacion vencida ya no (no se puede cerrar)
        getCon(vendedor1, "/api/calendario?desde=" + hoy.minusDays(10) + "&hasta=" + hoy)
                .andExpect(jsonPath("$.eventos.length()").value(2))
                .andExpect(jsonPath("$.eventos[0].tipo").value("COBRANZA"))
                .andExpect(jsonPath("$.eventos[0].atrasado").value(true))
                .andExpect(jsonPath("$.eventos[1].tipo").value("ENTREGA"));

        getCon(vendedor1, rango())
                .andExpect(jsonPath("$.eventos.length()").value(0))
                .andExpect(jsonPath("$.atrasados.length()").value(2))
                .andExpect(jsonPath("$.atrasados[0].tipo").value("COBRANZA"))
                .andExpect(jsonPath("$.atrasados[0].id").value(vencida))
                .andExpect(jsonPath("$.atrasados[0].atrasado").value(true))
                .andExpect(jsonPath("$.atrasados[1].tipo").value("ENTREGA"))
                .andExpect(jsonPath("$.cobranzasSinFecha").value(1))
                .andExpect(jsonPath("$.entregasSinFecha").value(1));
    }

    @Test
    @DisplayName("El vendedor solo ve su tienda; el admin ve todas o la que elige")
    void cadaTiendaLoSuyo() throws Exception {
        fiar(vendedor1, 1, hoy.plusDays(1));
        fiar(vendedor2, 1, hoy.plusDays(1));

        getCon(vendedor1, rango()).andExpect(jsonPath("$.eventos.length()").value(1))
                .andExpect(jsonPath("$.eventos[0].ubicacionId").value(datos.tienda1.getId()));
        getCon(vendedor1, rango() + "&ubicacionId=" + datos.tienda2.getId()).andExpect(status().isForbidden());
        String admin = datos.token(datos.admin);
        getCon(admin, rango()).andExpect(jsonPath("$.eventos.length()").value(2));
        getCon(admin, rango() + "&ubicacionId=" + datos.tienda2.getId())
                .andExpect(jsonPath("$.eventos.length()").value(1))
                .andExpect(jsonPath("$.eventos[0].ubicacionId").value(datos.tienda2.getId()));
        getCon(datos.token(datos.almacenero), rango()).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Cambia la fecha de un encargo pendiente; no acepta fechas pasadas ni rangos de mas de 62 dias")
    void reprogramarYValidar() throws Exception {
        Long encargo = encargar(vendedor1, hoy.plusDays(1));
        putCon(vendedor1, "/api/encargos/{id}/fecha-entrega", Map.of("fechaEntrega", hoy.plusDays(10).toString()),
                encargo)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fechaEntrega").value(hoy.plusDays(10).toString()));
        putCon(vendedor1, "/api/encargos/{id}/fecha-entrega", Map.of("fechaEntrega", hoy.minusDays(1).toString()),
                encargo).andExpect(status().isUnprocessableContent());
        postCon(vendedor1, "/api/encargos", Map.of("presentacionId", datos.presentacionId(cemento, 1), "cantidad", 1,
                "precioUnitario", 300, "fechaEntrega", hoy.minusDays(2).toString()))
                .andExpect(status().isUnprocessableContent());
        putCon(vendedor2, "/api/encargos/{id}/fecha-entrega", Map.of("fechaEntrega", hoy.plusDays(3).toString()),
                encargo).andExpect(status().isForbidden());

        getCon(vendedor1, "/api/calendario?desde=" + hoy + "&hasta=" + hoy.plusDays(62))
                .andExpect(status().isUnprocessableContent());
        getCon(vendedor1, "/api/calendario?desde=" + hoy + "&hasta=" + hoy.minusDays(1))
                .andExpect(status().isUnprocessableContent());
        // Sin fechas: el mes actual
        getCon(vendedor1, "/api/calendario")
                .andExpect(jsonPath("$.desde").value(hoy.withDayOfMonth(1).toString()));
    }
}
