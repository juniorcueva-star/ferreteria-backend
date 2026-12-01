package com.ferreteria.config;

import com.ferreteria.util.TextoSeguro;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JacksonModule;
import tools.jackson.databind.deser.jdk.StringDeserializer;
import tools.jackson.databind.deser.std.StdDeserializer;
import tools.jackson.databind.exc.InvalidFormatException;
import tools.jackson.databind.module.SimpleModule;

/**
 * Revisa TODOS los textos de las solicitudes JSON antes de que lleguen a los servicios (ver {@link TextoSeguro}):
 * asi ninguna pantalla nueva puede olvidarse de la regla. Un texto con codigo responde 400 con el campo y el motivo.
 */
@Configuration
public class TextoSeguroConfig {

    @Bean
    public JacksonModule textoSeguroModule() {
        SimpleModule modulo = new SimpleModule("texto-seguro");
        modulo.addDeserializer(String.class, new TextoSeguroDeserializer());
        return modulo;
    }

    /** Lee el texto como siempre y lo rechaza si trae codigo o caracteres invisibles. */
    static class TextoSeguroDeserializer extends StdDeserializer<String> {

        TextoSeguroDeserializer() {
            super(String.class);
        }

        @Override
        public String deserialize(JsonParser p, DeserializationContext ctxt) throws JacksonException {
            String valor = StringDeserializer.instance.deserialize(p, ctxt);
            String campo = p.currentName();
            if (TextoSeguro.esCampoLibre(campo)) {
                return valor;
            }
            String problema = TextoSeguro.problema(valor);
            if (problema != null) {
                throw new TextoNoPermitidoException(p, (campo == null ? "El texto" : campo) + ": " + problema, valor);
            }
            return valor;
        }
    }

    /** Error de un texto rechazado; el manejador de errores muestra su mensaje tal cual. */
    public static class TextoNoPermitidoException extends InvalidFormatException {

        TextoNoPermitidoException(JsonParser p, String mensaje, String valor) {
            super(p, mensaje, valor, String.class);
        }
    }
}
