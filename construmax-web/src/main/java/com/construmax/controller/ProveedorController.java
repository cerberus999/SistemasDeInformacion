package com.construmax.controller;

import com.construmax.dto.ProveedorRequestDTO;
import com.construmax.security.AuthInterceptor;
import com.construmax.security.Permisos;
import com.construmax.security.RequierePermiso;
import com.construmax.security.UsuarioAutenticado;
import com.construmax.service.ProveedorService;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/proveedores")
@RequierePermiso(Permisos.PROVEEDORES_VER)
@Tag(name = "Proveedores", description = "Proveedores, condiciones comerciales y productos que suministran")
public class ProveedorController {

    private final ProveedorService service;

    public ProveedorController(ProveedorService service) {
        this.service = service;
    }

    @GetMapping
    public List<Map<String, Object>> listar(@RequestParam(required = false) String q, @RequestParam(required = false) String estado) {
        return service.listar(q, estado);
    }

    @GetMapping("/{id}")
    public Map<String, Object> obtener(@PathVariable int id) {
        return service.obtener(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequierePermiso(Permisos.PROVEEDORES_ESCRIBIR)
    public Map<String, Object> crear(@RequestBody ProveedorRequestDTO req, @RequestAttribute(AuthInterceptor.ATTR) UsuarioAutenticado u) {
        return service.crear(req, u.username());
    }

    @PutMapping("/{id}")
    @RequierePermiso(Permisos.PROVEEDORES_ESCRIBIR)
    public Map<String, Object> editar(@PathVariable int id, @RequestBody ProveedorRequestDTO req, @RequestAttribute(AuthInterceptor.ATTR) UsuarioAutenticado u) {
        return service.editar(id, req, u.username());
    }

    /** Relaciona un producto con el proveedor y fija sus condiciones de compra (precio, plazo, mínimo). */
    @PutMapping("/{id}/productos/{sku}")
    @RequierePermiso(Permisos.PROVEEDORES_ESCRIBIR)
    public Map<String, Object> vincular(@PathVariable int id, @PathVariable String sku, @RequestBody Map<String, Object> b,
                                        @RequestAttribute(AuthInterceptor.ATTR) UsuarioAutenticado u) {
        return service.vincularProducto(id, sku.toUpperCase(), dec(b.get("precioUnitario")), ent(b.get("plazoDias")),
                dec(b.get("cantidadMinima")), (String) b.get("observaciones"), u.username());
    }

    @DeleteMapping("/{id}/productos/{sku}")
    @RequierePermiso(Permisos.PROVEEDORES_ESCRIBIR)
    public Map<String, Object> desvincular(@PathVariable int id, @PathVariable String sku, @RequestAttribute(AuthInterceptor.ATTR) UsuarioAutenticado u) {
        return service.desvincularProducto(id, sku.toUpperCase(), u.username());
    }

    private static BigDecimal dec(Object o) {
        if (o == null || o.toString().isBlank()) return null;
        try { return new BigDecimal(o.toString()); } catch (NumberFormatException e) { throw new IllegalArgumentException("Valor numérico inválido: " + o); }
    }

    private static Integer ent(Object o) {
        if (o == null || o.toString().isBlank()) return null;
        try { return Integer.valueOf(o.toString()); } catch (NumberFormatException e) { throw new IllegalArgumentException("Valor entero inválido: " + o); }
    }
}
