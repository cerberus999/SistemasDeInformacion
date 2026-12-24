package com.construmax.exception;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Base de las violaciones de reglas de negocio. Es no verificada para que las transacciones
 * de Spring hagan rollback automático. El código es el "estado" del contrato del A4 §4.2
 * (EXCEDE_PENDIENTE, CLAVE_REUTILIZADA, VALIDACION, ...).
 */
public class NegocioException extends RuntimeException {

    /** Código de error legible por máquina, p. ej. EXCEDE_PENDIENTE. */
    private final String codigo;
    /** Datos adicionales que se agregan a la respuesta (p. ej. linea, solicitado, pendiente). */
    private final Map<String, Object> detalles = new LinkedHashMap<>();

    public NegocioException(String codigo, String mensaje) {
        super(mensaje);
        this.codigo = codigo;
    }

    public String getCodigo() {
        return codigo;
    }

    public Map<String, Object> getDetalles() {
        return detalles;
    }

    public NegocioException con(String clave, Object valor) {
        detalles.put(clave, valor);
        return this;
    }
}
