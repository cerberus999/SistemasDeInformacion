package com.construmax.controller;

import com.construmax.dto.ResolucionDTO;
import com.construmax.security.AuthInterceptor;
import com.construmax.security.Permisos;
import com.construmax.security.RequierePermiso;
import com.construmax.security.UsuarioAutenticado;
import com.construmax.service.AlertaService;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/alertas")
@Tag(name = "Alertas", description = "Alertas de punto de pedido (A4 Fig. 7): PENDIENTE, ASIGNADA, EN_ATENCION, ATENDIDA, CERRADA, REABIERTA")
public class AlertaController {

    private final AlertaService service;

    public AlertaController(AlertaService service) {
        this.service = service;
    }

    @GetMapping
    public List<Map<String, Object>> listar(@RequestParam(required = false) String estado, @RequestParam(required = false) String destinatario) {
        return service.listar(estado, destinatario);
    }

    /** Reevalúa todos los productos contra su punto de reposición. */
    @PostMapping("/evaluar")
    @RequierePermiso(Permisos.ALERTAS_GESTIONAR)
    public Map<String, Object> evaluar() {
        return Map.of("alertasAbiertas", service.evaluarTodo());
    }

    @GetMapping("/{id}")
    public Map<String, Object> detalle(@PathVariable long id) {
        return service.detalle(id);
    }

    /** asignarResponsable() / notificar (Fig. 7). Cuerpo opcional: { "destinatario": "compras" }. */
    @PostMapping("/{id}/asignar")
    @RequierePermiso(Permisos.ALERTAS_GESTIONAR)
    public Map<String, Object> asignar(@PathVariable long id, @RequestBody(required = false) Map<String, String> b,
                                       @RequestAttribute(AuthInterceptor.ATTR) UsuarioAutenticado u) {
        return service.asignar(id, b == null ? null : b.get("destinatario"), u.username());
    }

    @PostMapping("/{id}/iniciar-seguimiento")
    @RequierePermiso(Permisos.ALERTAS_GESTIONAR)
    public Map<String, Object> iniciar(@PathVariable long id, @RequestAttribute(AuthInterceptor.ATTR) UsuarioAutenticado u) {
        return service.iniciarSeguimiento(id, u.username());
    }

    @PostMapping("/{id}/reasignar")
    @RequierePermiso(Permisos.ALERTAS_GESTIONAR)
    public Map<String, Object> reasignar(@PathVariable long id, @RequestBody(required = false) Map<String, String> b,
                                         @RequestAttribute(AuthInterceptor.ATTR) UsuarioAutenticado u) {
        return service.reasignar(id, b == null ? null : b.get("destinatario"), u.username());
    }

    /** registrarAccion() [evidencia]. Cuerpo: { "evidencia": "OC-... / solicitud #..." }. */
    @PostMapping("/{id}/registrar-accion")
    @RequierePermiso(Permisos.ALERTAS_GESTIONAR)
    public Map<String, Object> registrarAccion(@PathVariable long id, @RequestBody(required = false) Map<String, String> b,
                                               @RequestAttribute(AuthInterceptor.ATTR) UsuarioAutenticado u) {
        return service.registrarAccion(id, b == null ? null : b.get("evidencia"), u.username());
    }

    /** cerrar() [saldo > PP]. */
    @PostMapping("/{id}/cerrar")
    @RequierePermiso(Permisos.ALERTAS_GESTIONAR)
    public Map<String, Object> cerrar(@PathVariable long id, @RequestAttribute(AuthInterceptor.ATTR) UsuarioAutenticado u) {
        return service.cerrar(id, u.username());
    }
}
