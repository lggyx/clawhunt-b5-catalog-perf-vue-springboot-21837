package com.qingning.catalog.web.dto;

import java.math.BigDecimal;

public record UpdateProductRequest(BigDecimal price, Integer stock) {
}
