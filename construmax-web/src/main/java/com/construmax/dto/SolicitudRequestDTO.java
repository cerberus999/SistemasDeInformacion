package com.construmax.dto;

import java.math.BigDecimal;

public record SolicitudRequestDTO(String sku, String almacenId, Integer idProveedor, BigDecimal cantidad, String nota) { }
