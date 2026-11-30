package com.ferreteria.integracion;

import com.ferreteria.entity.Producto;
import com.ferreteria.entity.enums.UnidadBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Mapa del almacen: cada producto en un pasillo de color, un estante y un nivel, para guiar desde la puerta. */
class MapaAlmacenIntegrationTest extends IntegracionTestBase {

    private Producto perno;
    private Producto clavo;
    private String almacenero;

    @BeforeEach
    void preparar() throws Exception {
        perno = datos.producto("PER-1", UnidadBase.UNIDAD, "0.50");
        clavo = datos.producto("CLA-1", UnidadBase.UNIDAD, "0.10");
        cargarStock(perno, datos.almacen, 100);
        cargarStock(clavo, datos.almacen, 50);
        almacenero = datos.token(datos.almacenero);
    }

    private static Map<String, Object> lugar(Long productoId, Object pasillo, Object estante, Object nivel) {
        Map<String, Object> cuerpo = new HashMap<>();
        cuerpo.put("productoId", productoId);
        cuerpo.put("pasillo", pasillo);
        cuerpo.put("estante", estante);
        cuerpo.put("nivel", nivel);
        return cuerpo;
    }

    @Test
    @DisplayName("El almacenero ubica un producto en el mapa y el texto se arma solo; cualquiera ve el mapa")
    void ubicarYVerMapa() throws Exception {
        putCon(almacenero, "/api/inventario/stock/ubicacion-fisica", lugar(perno.getId(), "ROJO", 3, 3))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pasillo").value("ROJO"))
                .andExpect(jsonPath("$.estante").value(3))
                .andExpect(jsonPath("$.nivel").value(3))
                .andExpect(jsonPath("$.ubicacionFisica").value("Pasillo Rojo, estante 3, arriba"));
        putCon(almacenero, "/api/inventario/stock/ubicacion-fisica", lugar(clavo.getId(), "AZUL", 1, 1))
                .andExpect(jsonPath("$.ubicacionFisica").value("Pasillo Azul, estante 1, abajo"));

        // El almacenero ve el de su almacen sin indicarlo; el vendedor ve el del almacen pidiendolo
        getCon(almacenero, "/api/inventario/mapa")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ubicacionNombre").value("Almacen Central"))
                .andExpect(jsonPath("$.estantes").value(5))
                .andExpect(jsonPath("$.niveles").value(3))
                .andExpect(jsonPath("$.pasillos[0]").value("ROJO"))
                .andExpect(jsonPath("$.productos", hasSize(2)))
                .andExpect(jsonPath("$.productos[0].codigo").value("PER-1"))
                .andExpect(jsonPath("$.productos[0].cantidad").value(100))
                .andExpect(jsonPath("$.productos[1].pasillo").value("AZUL"));
        getCon(datos.token(datos.vendedor1), "/api/inventario/mapa?ubicacionId={id}", datos.almacen.getId())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productos", hasSize(2)));
        // El ADMIN sin indicar ubicacion ve el primer almacen
        getCon(datos.token(datos.admin), "/api/inventario/mapa")
                .andExpect(jsonPath("$.ubicacionId").value(datos.almacen.getId()));
        getCon(almacenero, "/api/inventario/stock?productoId={id}", perno.getId())
                .andExpect(jsonPath("$.contenido[0].pasillo").value("ROJO"));
    }

    @Test
    @DisplayName("Pasillo, estante y nivel van juntos y dentro del mapa; el texto libre saca al producto del mapa")
    void reglas() throws Exception {
        putCon(almacenero, "/api/inventario/stock/ubicacion-fisica", lugar(perno.getId(), "ROJO", 2, null))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.mensaje").value("Para ubicarlo en el mapa indique el pasillo, el estante y el nivel"));
        putCon(almacenero, "/api/inventario/stock/ubicacion-fisica", lugar(perno.getId(), "ROJO", 6, 1))
                .andExpect(status().isBadRequest());
        putCon(almacenero, "/api/inventario/stock/ubicacion-fisica", lugar(perno.getId(), "ROJO", 1, 4))
                .andExpect(status().isBadRequest());
        putCon(almacenero, "/api/inventario/stock/ubicacion-fisica", lugar(perno.getId(), "MORADO", 1, 1))
                .andExpect(status().isBadRequest());

        putCon(almacenero, "/api/inventario/stock/ubicacion-fisica", lugar(perno.getId(), "VERDE", 5, 2))
                .andExpect(status().isOk());
        putCon(almacenero, "/api/inventario/stock/ubicacion-fisica", Map.of("productoId", perno.getId(),
                "ubicacionFisica", "Vitrina del mostrador"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pasillo").doesNotExist())
                .andExpect(jsonPath("$.ubicacionFisica").value("Vitrina del mostrador"));
        getCon(almacenero, "/api/inventario/mapa").andExpect(jsonPath("$.productos", hasSize(0)));

        putCon(datos.token(datos.vendedor1), "/api/inventario/stock/ubicacion-fisica", lugar(perno.getId(), "ROJO", 1, 1))
                .andExpect(status().isForbidden());
    }
}
