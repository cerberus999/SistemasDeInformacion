package com.construmax.controller;

import com.construmax.dto.ReposicionRequestDTO;
import com.construmax.dto.ReposicionResponseDTO;
import com.construmax.service.ReposicionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/reposicion")
@Tag(name = "Reposición", description = "Motor de reposición (A5) - cálculo trazable")
public class ReposicionController {
    private final ReposicionService service;
    public ReposicionController(ReposicionService service) { this.service = service; }

    @PostMapping("/calcular")
    @Operation(summary = "Calcula sugerencia de reposición para SKU+almacén con snapshot/corte")
    public ResponseEntity<ReposicionResponseDTO> calcular(@Valid @RequestBody ReposicionRequestDTO req) {
        return ResponseEntity.ok(service.calcular(req));
    }
}
