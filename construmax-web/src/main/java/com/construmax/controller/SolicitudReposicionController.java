package com.construmax.controller;

import com.construmax.dto.SolicitudRequestDTO;
import com.construmax.security.AuthInterceptor;
import com.construmax.security.Permisos;
import com.construmax.security.RequierePermiso;
import com.construmax.security.UsuarioAutenticado;
import com.construmax.service.ReposicionSolicitudService;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/reposiciones")
@RequierePermiso(Permisos.REPOSICIONES_VER)
@Tag(name = "Reposiciones", description = "Productos a reponer y solicitudes de reposición")
public class SolicitudReposicionController {

    private final ReposicionSolicitudService service;

    public SolicitudReposicionController(ReposicionSolicitudService service) {
        this.service = service;
    }

    @GetMapping("/candidatos")
    public List<Map<String, Object>> candidatos() {
        return service.candidatos();
    }

    @GetMapping("/solicitudes")
    public List<Map<String, Object>> listar(@RequestParam(required = false) String estado) {
        return service.listar(estado);
    }

    @GetMapping("/solicitudes/{id}")
    public Map<String, Object> obtener(@PathVariable long id) {
        return service.obtener(id);
    }

    @PostMapping("/solicitudes")
    @ResponseStatus(HttpStatus.CREATED)
    @RequierePermiso(Permisos.REPOSICIONES_PREPARAR)
    public Map<String, Object> crear(@RequestBody SolicitudRequestDTO req, @RequestAttribute(AuthInterceptor.ATTR) UsuarioAutenticado u) {
        return service.crear(req, u.username());
    }

    @PutMapping("/solicitudes/{id}")
    @RequierePermiso(Permisos.REPOSICIONES_PREPARAR)
    public Map<String, Object> actualizar(@PathVariable long id, @RequestBody SolicitudRequestDTO req, @RequestAttribute(AuthInterceptor.ATTR) UsuarioAutenticado u) {
        return service.actualizar(id, req, u.username());
    }

    @PostMapping("/solicitudes/{id}/confirmar")
    @RequierePermiso(Permisos.REPOSICIONES_CONFIRMAR)
    public Map<String, Object> confirmar(@PathVariable long id, @RequestAttribute(AuthInterceptor.ATTR) UsuarioAutenticado u) {
        return service.confirmar(id, u.username());
    }

    @PostMapping("/solicitudes/{id}/cancelar")
    @RequierePermiso(Permisos.REPOSICIONES_PREPARAR)
    public Map<String, Object> cancelar(@PathVariable long id, @RequestAttribute(AuthInterceptor.ATTR) UsuarioAutenticado u) {
        return service.cancelar(id, u.username());
    }
}
