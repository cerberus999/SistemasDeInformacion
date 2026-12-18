package com.construmax.exception;

/**
 * Se lanza cuando una referencia_externa ya existe con contenido distinto (RN-01, RN-03).
 * Se responde HTTP 409 con código CLAVE_REUTILIZADA.
 */
public class ClaveReutilizadaException extends NegocioException {

    public ClaveReutilizadaException(String referenciaExterna) {
        super("CLAVE_REUTILIZADA",
              String.format(
                  "La referencia externa '%s' ya existe con un contenido distinto. "
                  + "No se puede reutilizar un número de remito con datos diferentes (RN-01).",
                  referenciaExterna));
    }
}
