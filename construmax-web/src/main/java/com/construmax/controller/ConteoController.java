package com.construmax.controller;

import com.construmax.dto.ConteoRequestDTO;
import com.construmax.dto.ResolucionDTO;
import com.construmax.security.AuthInterceptor;
import com.construmax.security.Permisos;
import com.construmax.security.RequierePermiso;
import com.construmax.security.UsuarioAutenticado;
import com.construmax.service.ConteoService;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/conteos")
@Tag(name = "Conteos físicos", description = "Conteos, diferencias y ajustes con autorización")
public class ConteoController {

    private final ConteoService service;

    public ConteoController(ConteoService service) {
        this.service = service;
    }

    @GetMapping
    public List<Map<String, Object>> listar(@RequestParam(required = false) String estado, @RequestParam(required = false) String sku) {
        return service.listar(estado, sku);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequierePermiso(Permisos.CONTEOS_REGISTRAR)
    public Map<String, Object> registrar(@RequestBody ConteoRequestDTO req, @RequestAttribute(AuthInterceptor.ATTR) UsuarioAutenticado u) {
        return service.registrar(req, u.username());
    }

    @PostMapping("/{id}/aprobar")
    @RequierePermiso(Permisos.CONTEOS_AUTORIZAR)
    public Map<String, Object> aprobar(@PathVariable long id, @RequestBody(required = false) ResolucionDTO b, @RequestAttribute(AuthInterceptor.ATTR) UsuarioAutenticado u) {
        return service.aprobar(id, u.username(), b == null ? null : b.nota());
    }

    @PostMapping("/{id}/rechazar")
    @RequierePermiso(Permisos.CONTEOS_AUTORIZAR)
    public Map<String, Object> rechazar(@PathVariable long id, @RequestBody(required = false) ResolucionDTO b, @RequestAttribute(AuthInterceptor.ATTR) UsuarioAutenticado u) {
        return service.rechazar(id, u.username(), b == null ? null : b.nota());
    }
}
