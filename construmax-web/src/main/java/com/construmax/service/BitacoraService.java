package com.construmax.service;

import com.construmax.domain.Bitacora;
import com.construmax.repository.BitacoraRepository;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Registro de operaciones importantes (A2 RC-01). Participa de la transacción de quien lo llama. */
@Service
public class BitacoraService {

    private final BitacoraRepository repo;

    public BitacoraService(BitacoraRepository repo) {
        this.repo = repo;
    }

    @Transactional
    public void registrar(String usuario, String accion, String entidad, String entidadId, String detalle) {
        registrarCambio(usuario, accion, entidad, entidadId, null, null, null, detalle);
    }

    /**
     * Registra un cambio con su estado anterior y nuevo (A2 RC-01, RF-02, RF-13): permite reconstruir
     * quién cambió qué, cuándo, desde qué valor y con qué referencia documental.
     */
    @Transactional
    public void registrarCambio(String usuario, String accion, String entidad, String entidadId,
                                String estadoAnterior, String estadoNuevo, String referencia, String detalle) {
        repo.save(Bitacora.builder().usuario(usuario).accion(accion).entidad(entidad).entidadId(entidadId)
                .estadoAnterior(estadoAnterior).estadoNuevo(estadoNuevo).referencia(referencia).detalle(detalle).build());
    }

    /**
     * Registra en una transacción independiente: sobrevive al rollback de la operación que se rechaza
     * (salida sin stock, login fallido, confirmación incompleta). Debe poder auditarse lo que NO se hizo.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void registrarAislado(String usuario, String accion, String entidad, String entidadId, String detalle) {
        registrar(usuario, accion, entidad, entidadId, detalle);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listar(String usuario, String accion, int limite) {
        return listar(usuario, accion, null, null, limite);
    }

    /** Historial filtrable también por entidad (p. ej. el historial de un producto o de una alerta). */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> listar(String usuario, String accion, String entidad, String entidadId, int limite) {
        int lim = Math.max(1, Math.min(limite, 500));
        return repo.buscar(vacioANull(usuario), vacioANull(accion), vacioANull(entidad), vacioANull(entidadId), PageRequest.of(0, lim))
                .stream().map(b -> Mapas.m("id", b.getId(), "fecha", b.getFecha(), "usuario", b.getUsuario(), "accion", b.getAccion(),
                        "entidad", b.getEntidad(), "entidadId", b.getEntidadId(), "estadoAnterior", b.getEstadoAnterior(),
                        "estadoNuevo", b.getEstadoNuevo(), "referencia", b.getReferencia(), "detalle", b.getDetalle())).toList();
    }

    private static String vacioANull(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
