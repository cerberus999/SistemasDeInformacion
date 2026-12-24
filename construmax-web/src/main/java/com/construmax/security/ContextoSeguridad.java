package com.construmax.security;

import com.construmax.exception.SinPermisoException;
import java.util.Optional;

/**
 * Usuario de la petición en curso. Permite que los servicios vuelvan a exigir el permiso aunque el
 * controlador ya lo haya validado (A4 §3.4: "Autorización en el servicio"). Las llamadas internas del
 * sistema (arranque, recálculo de alertas) no tienen usuario y se ejecutan como SISTEMA.
 */
public final class ContextoSeguridad {

    private static final ThreadLocal<UsuarioAutenticado> ACTUAL = new ThreadLocal<>();

    private ContextoSeguridad() { }

    static void establecer(UsuarioAutenticado u) { ACTUAL.set(u); }

    static void limpiar() { ACTUAL.remove(); }

    public static Optional<UsuarioAutenticado> actual() { return Optional.ofNullable(ACTUAL.get()); }

    /** Lanza SIN_PERMISO (403) si el usuario de la petición no tiene el permiso. */
    public static void exigir(String permiso) {
        UsuarioAutenticado u = ACTUAL.get();
        if (u != null && !u.puede(permiso)) {
            throw new SinPermisoException("Su rol (" + u.rol() + ") no tiene permiso para esta operación (" + permiso + ").");
        }
    }
}
