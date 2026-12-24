package com.construmax.dto;

import java.math.BigDecimal;

public record ConteoRequestDTO(String sku, String almacenId, BigDecimal contado, String observacion) { }
