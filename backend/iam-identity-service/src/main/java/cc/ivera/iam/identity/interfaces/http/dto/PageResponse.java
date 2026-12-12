package cc.ivera.iam.identity.interfaces.http.dto;

import cc.ivera.iam.common.web.json.NumericLong;

import java.util.List;

public record PageResponse<T>(
        List<T> items,
        @NumericLong long total,
        int page,
        int pageSize
) {}
