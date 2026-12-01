package com.ferreteria.security;

import com.ferreteria.exception.ApiException;
import com.ferreteria.exception.CodigoError;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Freno contra quien prueba contrasenas una tras otra: tras 5 intentos fallidos seguidos con el mismo usuario se
 * bloquea ese usuario 15 minutos (aunque luego acierte). Un acierto borra los fallos. Se guarda en memoria: con un
 * solo servidor basta; si se reinicia, los contadores empiezan de cero.
 */
@Component
public class IntentosLogin {

    static final int MAXIMO_FALLOS = 5;
    static final Duration BLOQUEO = Duration.ofMinutes(15);
    /** Fallos mas viejos que esto ya no cuentan. */
    static final Duration VENTANA = Duration.ofMinutes(15);
    /** Para no crecer sin limite si alguien prueba miles de usuarios distintos. */
    private static final int MAXIMO_USUARIOS = 10_000;

    private record Registro(int fallos, Instant primerFallo, Instant bloqueadoHasta) {
    }

    private final Map<String, Registro> registros = new ConcurrentHashMap<>();
    private Supplier<Instant> reloj = Instant::now;

    /** Responde 429 si el usuario esta bloqueado por demasiados fallos. */
    public void verificar(String usuario) {
        Registro r = registros.get(clave(usuario));
        Instant ahora = reloj.get();
        if (r != null && r.bloqueadoHasta() != null && ahora.isBefore(r.bloqueadoHasta())) {
            long minutos = Math.max(1, Duration.between(ahora, r.bloqueadoHasta()).toSeconds() / 60 + 1);
            throw new ApiException(CodigoError.DEMASIADOS_INTENTOS, "Demasiados intentos fallidos. Espere " + minutos
                    + (minutos == 1 ? " minuto" : " minutos") + " o pida al administrador que revise su contrasena");
        }
    }

    public void registrarFallo(String usuario) {
        Instant ahora = reloj.get();
        if (registros.size() >= MAXIMO_USUARIOS) {
            registros.entrySet().removeIf(e -> e.getValue().primerFallo().plus(VENTANA).isBefore(ahora)
                    && (e.getValue().bloqueadoHasta() == null || e.getValue().bloqueadoHasta().isBefore(ahora)));
        }
        registros.compute(clave(usuario), (k, r) -> {
            boolean vencido = r == null || r.primerFallo().plus(VENTANA).isBefore(ahora)
                    || (r.bloqueadoHasta() != null && !ahora.isBefore(r.bloqueadoHasta()));
            int fallos = vencido ? 1 : r.fallos() + 1;
            Instant primero = vencido ? ahora : r.primerFallo();
            return new Registro(fallos, primero, fallos >= MAXIMO_FALLOS ? ahora.plus(BLOQUEO) : null);
        });
    }

    public void registrarAcierto(String usuario) {
        registros.remove(clave(usuario));
    }

    /** Solo para pruebas: empieza de cero y permite mover el reloj. */
    public void reiniciar() {
        registros.clear();
        reloj = Instant::now;
    }

    /** Solo para pruebas: simula que paso el tiempo. */
    public void usarReloj(Supplier<Instant> nuevo) {
        reloj = nuevo;
    }

    private static String clave(String usuario) {
        return usuario == null ? "" : usuario.trim().toLowerCase(Locale.ROOT);
    }
}
