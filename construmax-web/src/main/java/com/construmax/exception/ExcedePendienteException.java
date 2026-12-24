package com.construmax.exception;

import java.math.BigDecimal;

/**
 * La cantidad a recibir supera el pendiente vigente de la línea de orden (A2 RN-02).
 * HTTP 409 { "estado": "EXCEDE_PENDIENTE", "linea", "solicitado", "pendiente", "mensaje" } (A4 §4.2).
 */
public class ExcedePendienteException extends NegocioException {

    public ExcedePendienteException(String sku, String idOrden, int nroLinea,
                                    BigDecimal solicitado, BigDecimal pendiente) {
        super("EXCEDE_PENDIENTE", String.format(
                "La cantidad supera el pendiente; no se registró nada. Línea %d de %s (%s): solicitado %s, pendiente %s.",
                nroLinea, idOrden, sku, plano(solicitado), plano(pendiente)));
        con("linea", nroLinea);
        con("solicitado", solicitado);
        con("pendiente", pendiente);
    }

    private static String plano(BigDecimal n) { return n.stripTrailingZeros().toPlainString(); }
}
