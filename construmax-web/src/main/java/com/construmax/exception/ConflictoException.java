package com.construmax.exception;

/** Conflicto con el estado actual (duplicados, clave reutilizada, estado inválido): HTTP 409. */
public class ConflictoException extends NegocioException {
    public ConflictoException(String codigo, String mensaje) { super(codigo, mensaje); }
}
