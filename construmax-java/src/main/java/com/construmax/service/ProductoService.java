package com.construmax.service;

import com.construmax.dto.ProductoResumenDTO;
import com.construmax.repository.ProductoRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Listado de productos activos para los selectores de la interfaz (RF-01). */
@Service
public class ProductoService {

    private final ProductoRepository productoRepo;

    public ProductoService(ProductoRepository productoRepo) {
        this.productoRepo = productoRepo;
    }

    @Transactional(readOnly = true)
    public List<ProductoResumenDTO> listarActivos() {
        return productoRepo.findActivosConUnidad().stream()
                .map(p -> ProductoResumenDTO.builder()
                        .sku(p.getSku())
                        .nombre(p.getNombre())
                        .unidad(p.getUnidadMedida() != null ? p.getUnidadMedida().getNombre() : null)
                        .puntoPedido(p.getPuntoPedido())
                        .build())
                .toList();
    }
}
