package com.construmax.exception;

/**
 * Base de las violaciones de reglas de negocio. Es no verificada para que las transacciones
 * de Spring hagan rollback automático.
 */
public class NegocioException extends RuntimeException {

    /** Código de error legible por máquina, p. ej. EXCEDE_PENDIENTE. */
    private final String codigo;

    public NegocioException(String codigo, String mensaje) {
        super(mensaje);
        this.codigo = codigo;
    }

    public String getCodigo() {
        return codigo;
    }
}
