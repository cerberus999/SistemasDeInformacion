package com.construmax.exception;

import java.math.BigDecimal;

/**
 * Se lanza cuando la cantidad a recibir supera el pendiente de la línea de orden (RN-02).
 * Se responde HTTP 409 con código EXCEDE_PENDIENTE.
 */
public class ExcedePendienteException extends NegocioException {

    public ExcedePendienteException(String sku, String idOrden, int nroLinea,
                                    BigDecimal solicitado, BigDecimal pendiente) {
        super("EXCEDE_PENDIENTE",
              String.format(
                  "La cantidad a recibir (%.3f) supera la pendiente (%.3f) "
                  + "para SKU=%s, Orden=%s, Línea=%d",
                  solicitado, pendiente, sku, idOrden, nroLinea));
    }
}
