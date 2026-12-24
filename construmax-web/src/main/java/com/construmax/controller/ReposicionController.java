package com.construmax.controller;

import com.construmax.dto.ReposicionRequestDTO;
import com.construmax.dto.ReposicionResponseDTO;
import com.construmax.service.ReposicionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import com.construmax.security.Permisos;
import com.construmax.security.RequierePermiso;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/reposicion")
@Tag(name = "Reposición", description = "Motor de reposición (A5) - cálculo trazable")
public class ReposicionController {
    private final ReposicionService service;
    public ReposicionController(ReposicionService service) { this.service = service; }

    @PostMapping("/calcular")
    @RequierePermiso(Permisos.REPOSICIONES_VER)
    @Operation(summary = "Calcula sugerencia de reposición para SKU+almacén con snapshot/corte")
    public ResponseEntity<ReposicionResponseDTO> calcular(@Valid @RequestBody ReposicionRequestDTO req,
            @RequestAttribute(com.construmax.security.AuthInterceptor.ATTR) com.construmax.security.UsuarioAutenticado u) {
        return ResponseEntity.ok(service.calcularYRegistrar(req, u.username()));
    }
}
