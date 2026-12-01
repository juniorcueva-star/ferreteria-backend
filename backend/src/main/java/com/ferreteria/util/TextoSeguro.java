package com.ferreteria.util;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Regla unica para todo texto que entra al sistema (formularios, API e importacion de Excel): no se aceptan
 * etiquetas HTML ni scripts ("&lt;script&gt;", "&lt;img onerror=...&gt;") ni caracteres de control invisibles.
 * Los simbolos normales de una ferreteria si se aceptan: 3/8", N°, Ø, 1/2 x 2", 25%, (caja), A&amp;B, etc.
 * Las contrasenas no pasan por esta regla (pueden tener cualquier simbolo).
 */
public final class TextoSeguro {

    /** Un "&lt;" seguido de una letra, "/", "!" o "?" es el inicio de una etiqueta HTML o un comentario. */
    private static final Pattern ETIQUETA = Pattern.compile("<\\s*[\\p{L}/!?]");
    /** Caracteres de control (invisibles) salvo salto de linea, retorno y tabulador. */
    private static final Pattern CONTROL = Pattern.compile("[\\p{Cc}&&[^\\n\\r\\t]]");
    private static final Pattern SCRIPT_EN_ENLACE = Pattern.compile("(?i)javascript\\s*:");

    private TextoSeguro() {
    }

    /** Motivo por el que el texto no se acepta, o null si esta bien. */
    public static String problema(String texto) {
        if (texto == null || texto.isEmpty()) {
            return null;
        }
        if (CONTROL.matcher(texto).find()) {
            return "tiene caracteres invisibles no permitidos";
        }
        if (ETIQUETA.matcher(texto).find() || SCRIPT_EN_ENLACE.matcher(texto).find()) {
            return "no se permite código ni etiquetas como <...>";
        }
        return null;
    }

    /** Las contrasenas pueden tener cualquier simbolo: no se revisan. */
    public static boolean esCampoLibre(String campo) {
        if (campo == null) {
            return false;
        }
        String nombre = campo.toLowerCase(Locale.ROOT);
        return nombre.contains("password") || nombre.contains("contrasena");
    }
}
