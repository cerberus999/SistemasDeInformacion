package com.construmax.controller;

import com.construmax.security.AuthInterceptor;
import com.construmax.security.Permisos;
import com.construmax.security.RequierePermiso;
import com.construmax.security.UsuarioAutenticado;
import com.construmax.service.UsuarioService;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

/** Administración de usuarios y roles (rol Soporte). La lógica está en {@link UsuarioService}. */
@RestController
@RequestMapping("/api/usuarios")
@RequierePermiso(Permisos.USUARIOS_ADMINISTRAR)
@Tag(name = "Usuarios", description = "Administración de usuarios y roles")
public class UsuarioController {

    private final UsuarioService service;

    public UsuarioController(UsuarioService service) {
        this.service = service;
    }

    @GetMapping
    public List<Map<String, Object>> listar() {
        return service.listar();
    }

    @PostMapping
    public Map<String, Object> crear(@RequestBody Map<String, String> b, @RequestAttribute(AuthInterceptor.ATTR) UsuarioAutenticado u) {
        return service.crear(b.get("username"), b.get("nombre"), b.get("rol"), b.get("password"), u.username());
    }

    @PutMapping("/{id}")
    public Map<String, Object> editar(@PathVariable int id, @RequestBody Map<String, Object> b, @RequestAttribute(AuthInterceptor.ATTR) UsuarioAutenticado u) {
        String rol = b.get("rol") == null ? null : b.get("rol").toString();
        Boolean activo = b.get("activo") == null ? null : Boolean.parseBoolean(b.get("activo").toString());
        String password = b.get("password") == null ? null : b.get("password").toString();
        return service.editar(id, rol, activo, password, u.id(), u.username());
    }
}
