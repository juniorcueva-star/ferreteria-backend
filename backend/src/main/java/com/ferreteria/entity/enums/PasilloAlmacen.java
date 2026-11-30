package com.ferreteria.entity.enums;

/**
 * Pasillos del mapa del almacen, por color para que cualquiera los reconozca. El orden es el de la entrada: ROJO y
 * AZUL a la izquierda de la puerta, VERDE y NARANJA a la derecha. Debe coincidir con el CHECK ck_stock_pasillo y con
 * el mapa del frontend (src/logica/mapaAlmacen.ts).
 */
public enum PasilloAlmacen {
    ROJO("Rojo"),
    AZUL("Azul"),
    VERDE("Verde"),
    NARANJA("Naranja");

    public static final int ESTANTES = 5;
    public static final int NIVELES = 3;

    private final String nombre;

    PasilloAlmacen(String nombre) {
        this.nombre = nombre;
    }

    public String nombre() {
        return nombre;
    }

    /** "Pasillo Rojo, estante 3, arriba": se guarda tambien como ubicacion_fisica para listados y documentos. */
    public String texto(int estante, int nivel) {
        return "Pasillo " + nombre + ", estante " + estante + ", " + nombreNivel(nivel);
    }

    public static String nombreNivel(int nivel) {
        return switch (nivel) {
            case 1 -> "abajo";
            case 2 -> "al medio";
            default -> "arriba";
        };
    }
}
