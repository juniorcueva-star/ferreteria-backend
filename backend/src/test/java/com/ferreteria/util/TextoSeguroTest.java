package com.ferreteria.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TextoSeguroTest {

    @Test
    @DisplayName("Acepta los simbolos normales de una ferreteria")
    void aceptaSimbolosDeFerreteria() {
        for (String texto : new String[] {"Perno hexagonal 3/8\" x 2\"", "Alambre N° 16", "Tubo Ø 1/2", "Descuento 25% (caja)",
                "A&B Importaciones S.A.C.", "Cinta 3M - 18mm x 20m", "Menor < 5 kg", "Línea 1\nLínea 2", "Ñandú ü"}) {
            assertThat(TextoSeguro.problema(texto)).as(texto).isNull();
        }
    }

    @Test
    @DisplayName("Rechaza etiquetas HTML, scripts y caracteres invisibles")
    void rechazaCodigo() {
        for (String texto : new String[] {"<script>alert(1)</script>", "<img src=x onerror=alert(1)>", "hola </b>",
                "<!-- comentario -->", "< svg onload=alert(1)>", "javascript:alert(1)", "<?php echo 1 ?>"}) {
            assertThat(TextoSeguro.problema(texto)).as(texto).isEqualTo("no se permite código ni etiquetas como <...>");
        }
        assertThat(TextoSeguro.problema("Ana\u0000Lopez")).isEqualTo("tiene caracteres invisibles no permitidos");
        assertThat(TextoSeguro.problema("Ana\u0007")).isNotNull();
    }

    @Test
    @DisplayName("Las contrasenas no se revisan")
    void contrasenasLibres() {
        assertThat(TextoSeguro.esCampoLibre("password")).isTrue();
        assertThat(TextoSeguro.esCampoLibre("passwordNueva")).isTrue();
        assertThat(TextoSeguro.esCampoLibre("nombre")).isFalse();
        assertThat(TextoSeguro.esCampoLibre(null)).isFalse();
    }
}
