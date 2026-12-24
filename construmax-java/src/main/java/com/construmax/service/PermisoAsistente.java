package com.construmax.service;

import com.construmax.exception.AccesoDenegadoException;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Permisos del asistente por rol (A4 P7: "el rol tiene permiso para consultar existencias").
 * El rol llega en la cabecera X-Rol. La autenticación real queda fuera de A6; aquí se aplica la
 * regla de autorización sobre el rol declarado.
 *
 * - EXISTENCIA: ALMACEN, COMPRAS, VENTAS, SOPORTE, ADMINISTRACION.
 * - REPOSICION (incluye la pregunta general sobre el catálogo): ALMACEN, COMPRAS, ADMINISTRACION.
 */
public final class PermisoAsistente {
    private static final Map<String, Set<String>> PERMISOS = Map.of(
            "EXISTENCIA", Set.of("ALMACEN", "COMPRAS", "VENTAS", "SOPORTE", "ADMINISTRACION"),
            "REPOSICION", Set.of("ALMACEN", "COMPRAS", "ADMINISTRACION"));

    private PermisoAsistente() { }

    public static void verificar(String rol, String tipoConsulta) {
        if (rol == null || rol.isBlank()) {
            throw new AccesoDenegadoException("Falta el rol del usuario (cabecera X-Rol). El asistente solo responde a roles autorizados.");
        }
        String r = rol.trim().toUpperCase(Locale.ROOT);
        String tipo = tipoConsulta == null ? "" : tipoConsulta.trim().toUpperCase(Locale.ROOT);
        Set<String> permitidos = PERMISOS.get(tipo);
        // Tipo desconocido: lo resuelve el servicio pidiendo aclaración; basta con que el rol exista.
        if (permitidos == null) {
            if (PERMISOS.get("EXISTENCIA").contains(r)) return;
            throw new AccesoDenegadoException("El rol " + r + " no tiene permiso para usar el asistente.");
        }
        if (!permitidos.contains(r)) {
            throw new AccesoDenegadoException("El rol " + r + " no tiene permiso para consultas de " + tipo
                    + ". Permitidos: " + String.join(", ", permitidos.stream().sorted().toList()) + ".");
        }
    }
}
