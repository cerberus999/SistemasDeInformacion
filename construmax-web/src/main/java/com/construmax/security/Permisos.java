package com.construmax.security;

import java.util.Map;
import java.util.Set;

/** Matriz única de permisos por rol. El frontend recibe la lista desde /api/auth/me. */
public final class Permisos {

    private Permisos() { }

    public static final String PRODUCTOS_ESCRIBIR   = "productos:escribir";
    public static final String PROVEEDORES_VER      = "proveedores:ver";
    public static final String PROVEEDORES_ESCRIBIR = "proveedores:escribir";
    public static final String MOVIMIENTOS_REGISTRAR = "movimientos:registrar";
    public static final String CONTEOS_REGISTRAR    = "conteos:registrar";
    public static final String CONTEOS_AUTORIZAR    = "conteos:autorizar";
    public static final String ALERTAS_GESTIONAR    = "alertas:gestionar";
    public static final String REPOSICIONES_VER     = "reposiciones:ver";
    public static final String REPOSICIONES_PREPARAR = "reposiciones:preparar";
    public static final String REPOSICIONES_CONFIRMAR = "reposiciones:confirmar";
    public static final String BITACORA_VER         = "bitacora:ver";
    public static final String USUARIOS_ADMINISTRAR = "usuarios:administrar";
    public static final String PRUEBAS_EJECUTAR     = "pruebas:ejecutar";

    /**
     * Roles = actores del A2/A4 (§1.3). Todos pueden consultar productos, existencias, movimientos,
     * alertas y usar el asistente (A4 F-02: consulta según permisos).
     *  - Almacén: registra catálogo, recibe mercadería, registra movimientos y conteos (P1, P3, P4).
     *            No autoriza ajustes.
     *  - Compras: gestiona proveedores y órdenes, sigue alertas y decide reposición (P2, P3, P5, P6).
     *  - Administración: autoriza ajustes por diferencia de conteo, revisa trazabilidad y reportes
     *            (P3, P4, P5). No opera la recepción diaria ni la carga de movimientos.
     *  - Ventas: consulta existencias disponibles y usa el asistente (P4, P7). No modifica inventario.
     *  - Soporte: atiende consultas técnicas, permisos y bitácoras (P7 y soporte técnico P1-P7).
     *            No reemplaza la aprobación del área dueña del dato.
     */
    private static final Map<String, Set<String>> POR_ROL = Map.of(
            "ALMACEN", Set.of(PRODUCTOS_ESCRIBIR, MOVIMIENTOS_REGISTRAR, CONTEOS_REGISTRAR),
            "COMPRAS", Set.of(PROVEEDORES_VER, PROVEEDORES_ESCRIBIR, ALERTAS_GESTIONAR,
                    REPOSICIONES_VER, REPOSICIONES_PREPARAR, REPOSICIONES_CONFIRMAR),
            "ADMINISTRACION", Set.of(CONTEOS_AUTORIZAR, BITACORA_VER, PROVEEDORES_VER, REPOSICIONES_VER),
            "VENTAS", Set.of(),
            "SOPORTE", Set.of(USUARIOS_ADMINISTRAR, BITACORA_VER, PRUEBAS_EJECUTAR));

    /** Nombre legible del rol. */
    public static String nombreRol(String rol) {
        return switch (rol) {
            case "ALMACEN" -> "Almacén";
            case "COMPRAS" -> "Compras";
            case "ADMINISTRACION" -> "Administración";
            case "VENTAS" -> "Ventas";
            case "SOPORTE" -> "Soporte";
            default -> rol;
        };
    }

    public static Set<String> deRol(String rol) {
        return POR_ROL.getOrDefault(rol, Set.of());
    }

    public static boolean esRolValido(String rol) {
        return POR_ROL.containsKey(rol);
    }
}
