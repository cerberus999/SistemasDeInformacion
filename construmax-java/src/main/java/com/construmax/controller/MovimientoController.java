package com.construmax.controller;

import com.construmax.dto.MovimientoHistDTO;
import com.construmax.dto.MovimientoRequestDTO;
import com.construmax.dto.MovimientoResponseDTO;
import com.construmax.service.MovimientoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Entradas, salidas y ajustes con historial (RF-06, RF-07). */
@RestController
@RequestMapping("/api/movimientos")
@Tag(name = "Movimientos", description = "Entradas, salidas, ajustes e historial por almacén")
public class MovimientoController {
    private final MovimientoService service;

    public MovimientoController(MovimientoService service) {
        this.service = service;
    }

    @PostMapping
    @Operation(summary = "Registrar movimiento. 201 REGISTRADO, 200 DUPLICADO, 409 SALDO_INSUFICIENTE o CLAVE_REUTILIZADA")
    public ResponseEntity<MovimientoResponseDTO> registrar(
            @org.springframework.web.bind.annotation.RequestHeader(value = "X-Rol", required = false) String rol,
            @Valid @RequestBody MovimientoRequestDTO req) {
        // RF-11 / RN-05: solo Administración autoriza un ajuste (Almacén "no autoriza ajustes por encima de su rol").
        if ("AJUSTE".equalsIgnoreCase(req.getTipo()) && (rol == null || !"ADMINISTRACION".equalsIgnoreCase(rol.trim()))) {
            throw new com.construmax.exception.AccesoDenegadoException(
                    "Solo el rol ADMINISTRACION puede registrar un AJUSTE (RF-11, RN-05). Rol recibido: " + (rol == null ? "ninguno" : rol) + ".");
        }
        MovimientoResponseDTO r = service.registrar(req);
        return ResponseEntity.status("REGISTRADO".equals(r.getResultado()) ? HttpStatus.CREATED : HttpStatus.OK).body(r);
    }

    @GetMapping
    @Operation(summary = "Historial de un producto en un almacén (más reciente primero)")
    public List<MovimientoHistDTO> historial(@RequestParam String sku,
                                             @RequestParam(defaultValue = "Central") String almacenId,
                                             @RequestParam(defaultValue = "50") int limite) {
        return service.historial(sku, almacenId, limite);
    }
}
