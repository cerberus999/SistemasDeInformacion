package com.construmax.exception;

/**
 * Conflicto con el estado actual de los datos: SKU duplicado, saldo insuficiente o registro con
 * referencias. Se responde HTTP 409 con el código de negocio; la transacción hace rollback.
 */
public class ConflictoException extends NegocioException {
    public ConflictoException(String codigo, String mensaje) {
        super(codigo, mensaje);
    }
}
