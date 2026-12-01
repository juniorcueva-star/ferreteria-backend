package com.ferreteria.integracion;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Lo que entra al sistema: ningun texto con codigo (en ningun campo de ninguna pantalla) y freno a quien prueba
 * contrasenas.
 */
class SeguridadEntradasIntegrationTest extends IntegracionTestBase {

    private Map<String, Object> producto(String codigo, String nombre) {
        return Map.of("codigo", codigo, "nombre", nombre, "categoriaId", datos.producto("BASE-" + codigo,
                        com.ferreteria.entity.enums.UnidadBase.UNIDAD, "1.00").getCategoria().getId(),
                "unidadBase", "UNIDAD", "presentaciones", List.of(Map.of("nombre", "Unidad", "factor", 1, "precioVenta", 3)));
    }

    private org.springframework.test.web.servlet.ResultActions login(Map<String, Object> cuerpo) throws Exception {
        return mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/auth/login")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(cuerpo)));
    }

    @Test
    @DisplayName("Ningun texto con etiquetas o scripts entra, en ningun campo; los simbolos de ferreteria si")
    void textosConCodigo() throws Exception {
        String admin = datos.token(datos.admin);
        postCon(admin, "/api/productos", producto("XSS-1", "<img src=x onerror=alert(1)>"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("VALIDACION"))
                .andExpect(jsonPath("$.detalle[0]").value("nombre: no se permite código ni etiquetas como <...>"));
        // Tambien en campos que no son nombres (observacion de un traslado, motivo de un ajuste...)
        postCon(admin, "/api/inventario/ajustes", Map.of("ubicacionId", datos.tienda1.getId(), "tipo", "ENTRADA",
                "motivo", "<script>robar()</script>", "detalles", List.of()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detalle[0]").value(containsString("motivo")));
        postCon(admin, "/api/proveedores", Map.of("ruc", "20123456789", "razonSocial", "Aceros\u0000 SAC"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detalle[0]").value("razonSocial: tiene caracteres invisibles no permitidos"));

        postCon(admin, "/api/productos", producto("PER-OK", "Perno hexagonal 3/8\" x 2\" N° 5 (caja) 25%"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.nombre").value("Perno hexagonal 3/8\" x 2\" N° 5 (caja) 25%"));
    }

    @Test
    @DisplayName("Los mensajes de validacion salen en castellano")
    void mensajesEnCastellano() throws Exception {
        postCon(datos.token(datos.admin), "/api/inventario/ajustes", Map.of("ubicacionId", datos.tienda1.getId(),
                "tipo", "ENTRADA", "motivo", "Prueba de idioma", "detalles", List.of(Map.of("productoId", 1, "cantidad", -5))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detalle[0]").value("detalles[0].cantidad: debe ser mayor que 0"));
    }

    @Test
    @DisplayName("La contrasena puede tener cualquier simbolo")
    void contrasenaConSimbolos() throws Exception {
        String vendedor = datos.token(datos.vendedor1);
        putCon(vendedor, "/api/auth/password", Map.of("passwordActual", DatosPrueba.PASSWORD, "passwordNueva", "<Clave>#2026!"))
                .andExpect(status().is2xxSuccessful());
    }

    @Test
    @DisplayName("Tras 5 contrasenas equivocadas el usuario queda bloqueado 15 minutos, aunque luego acierte")
    void bloqueoPorIntentos() throws Exception {
        for (int i = 0; i < 4; i++) {
            login(Map.of("username", "vendedor1", "password", "mala" + i))
                    .andExpect(status().isUnauthorized());
        }
        // Un acierto antes del quinto fallo borra la cuenta
        login(Map.of("username", "vendedor1", "password", DatosPrueba.PASSWORD)).andExpect(status().isOk());
        for (int i = 0; i < 5; i++) {
            login(Map.of("username", "VENDEDOR1", "password", "mala" + i))
                    .andExpect(status().isUnauthorized());
        }
        login(Map.of("username", "vendedor1", "password", DatosPrueba.PASSWORD))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.codigo").value("DEMASIADOS_INTENTOS"))
                .andExpect(jsonPath("$.mensaje").value(containsString("Espere 15 minutos")));
        // Otro usuario no se ve afectado
        login(Map.of("username", "vendedor2", "password", DatosPrueba.PASSWORD)).andExpect(status().isOk());

        Instant despues = Instant.now().plus(Duration.ofMinutes(16));
        intentosLogin.usarReloj(() -> despues);
        login(Map.of("username", "vendedor1", "password", DatosPrueba.PASSWORD)).andExpect(status().isOk());
    }
}
