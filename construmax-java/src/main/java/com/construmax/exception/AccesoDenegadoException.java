package com.construmax.exception;

/** El rol informado no tiene permiso para la operación (A4 P7: precondición de permisos). HTTP 403. */
public class AccesoDenegadoException extends NegocioException {
    public AccesoDenegadoException(String mensaje) {
        super("ACCESO_DENEGADO", mensaje);
    }
}
