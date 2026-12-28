package com.qingning.catalog.web.dto;

/**
 * 批量聚合得到的评价摘要（列表页每页一次 GROUP BY 查询）。
 */
public record ReviewSummary(long count, double avg) {

    public static ReviewSummary of(long count, double avg) {
        return new ReviewSummary(count, Math.round(avg * 100) / 100.0);
    }
}
