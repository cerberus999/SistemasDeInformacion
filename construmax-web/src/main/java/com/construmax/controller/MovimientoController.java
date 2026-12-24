package com.construmax.controller;

import com.construmax.dto.SalidaRequestDTO;
import com.construmax.security.AuthInterceptor;
import com.construmax.security.Permisos;
import com.construmax.security.RequierePermiso;
import com.construmax.security.UsuarioAutenticado;
import com.construmax.service.MovimientoService;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/movimientos")
@Tag(name = "Movimientos", description = "Salidas de inventario e historial de movimientos (las entradas se registran en /api/recepciones)")
public class MovimientoController {

    private final MovimientoService service;

    public MovimientoController(MovimientoService service) {
        this.service = service;
    }

    @GetMapping
    public List<Map<String, Object>> historial(@RequestParam(required = false) String sku, @RequestParam(required = false) String almacenId,
                                               @RequestParam(required = false) String tipo, @RequestParam(defaultValue = "100") int limite) {
        return service.historial(sku, almacenId, tipo, limite);
    }

    /** 201 si se registra, 200 si la referencia ya estaba registrada (duplicado), 422 si no alcanza el stock. */
    @PostMapping("/salidas")
    @RequierePermiso(Permisos.MOVIMIENTOS_REGISTRAR)
    public ResponseEntity<Map<String, Object>> salida(@RequestBody SalidaRequestDTO req, @RequestAttribute(AuthInterceptor.ATTR) UsuarioAutenticado u) {
        Map<String, Object> r = service.registrarSalida(req, u.username());
        return ResponseEntity.status("DUPLICADA".equals(r.get("resultado")) ? HttpStatus.OK : HttpStatus.CREATED).body(r);
    }
}
