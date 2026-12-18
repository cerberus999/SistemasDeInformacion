package com.construmax.service;

import com.construmax.domain.LineaOrden;
import com.construmax.domain.OrdenCompra;
import com.construmax.dto.LineaOrdenDTO;
import com.construmax.dto.OrdenDTO;
import com.construmax.dto.OrdenResumenDTO;
import com.construmax.repository.OrdenCompraRepository;
import jakarta.persistence.EntityNotFoundException;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Consulta de órdenes de compra para la pantalla de recepción. Solo lectura.
 * El pendiente se recalcula en el servidor; el cliente no lo decide.
 */
@Service
public class OrdenService {

    private final OrdenCompraRepository ordenRepo;

    public OrdenService(OrdenCompraRepository ordenRepo) {
        this.ordenRepo = ordenRepo;
    }

    /** Devuelve la orden con sus líneas y pendientes vigentes. */
    @Transactional(readOnly = true)
    public OrdenDTO consultar(String id) {
        OrdenCompra orden = ordenRepo.findByIdWithProveedor(id)
                .orElseThrow(() -> new EntityNotFoundException("Orden no encontrada: " + id));

        List<LineaOrdenDTO> lineas = orden.getLineas().stream()
                .sorted(Comparator.comparing((LineaOrden l) -> l.getId().getNroLinea()))
                .map(l -> LineaOrdenDTO.builder()
                        .nroLinea(l.getId().getNroLinea())
                        .sku(l.getProducto().getSku())
                        .producto(l.getProducto().getNombre())
                        .unidad(l.getProducto().getUnidadMedida() != null
                                ? l.getProducto().getUnidadMedida().getNombre() : null)
                        .cantidadPedida(l.getCantidadPedida())
                        .recibidaAcum(l.getRecibidaAcum())
                        .pendiente(l.getCantidadPedida().subtract(l.getRecibidaAcum()))
                        .build())
                .toList();

        return OrdenDTO.builder()
                .id(orden.getId())
                .proveedor(orden.getProveedor().getRazonSocial())
                .estado(orden.getEstado())
                .fecha(orden.getFecha())
                .lineas(lineas)
                .build();
    }

    /** Lista las órdenes, más recientes primero, con sus líneas pendientes. Filtra por estado. */
    @Transactional(readOnly = true)
    public List<OrdenResumenDTO> listar(String estado) {
        return ordenRepo.findAllWithProveedor().stream()
                .filter(o -> estado == null || estado.isBlank() || o.getEstado().equalsIgnoreCase(estado))
                .map(o -> OrdenResumenDTO.builder()
                        .id(o.getId())
                        .proveedor(o.getProveedor().getRazonSocial())
                        .estado(o.getEstado())
                        .fecha(o.getFecha())
                        .lineasTotal(o.getLineas().size())
                        .lineasPendientes((int) o.getLineas().stream()
                                .filter(l -> l.getCantidadPedida().compareTo(l.getRecibidaAcum()) > 0)
                                .count())
                        .build())
                .toList();
    }
}
