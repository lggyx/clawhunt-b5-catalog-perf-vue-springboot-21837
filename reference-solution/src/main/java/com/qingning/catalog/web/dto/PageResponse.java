package com.qingning.catalog.web.dto;

import java.util.List;

/**
 * 列表分页响应：{items, page, pageSize, total, totalPages}。
 */
public record PageResponse<T>(List<T> items, int page, int pageSize, long total, int totalPages) {
}
