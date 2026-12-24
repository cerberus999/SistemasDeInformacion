package com.construmax.service;

import java.util.LinkedHashMap;
import java.util.Map;

/** Arma los mapas de respuesta de la API conservando el orden de los campos y admitiendo valores nulos. */
final class Mapas {
    private Mapas() { }

    static Map<String, Object> m(Object... kv) {
        Map<String, Object> r = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) r.put((String) kv[i], kv[i + 1]);
        return r;
    }
}
