package com.chengtan.venue.service.impl;

import com.chengtan.cloud.CatalogClient;
import com.chengtan.cloud.VenueLocalReader;
import com.chengtan.common.BizException;
import com.chengtan.common.ErrorCode;
import com.chengtan.common.PageResult;
import com.chengtan.metrics.TicketMetrics;
import com.chengtan.venue.dto.VenueCardVO;
import com.chengtan.venue.dto.VenueDetailVO;
import com.chengtan.venue.entity.VenueType;
import com.chengtan.venue.service.VenueService;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.function.Supplier;

/**
 * 远程调用实现：app.cloud.catalog-remote=true 时生效。
 *
 * 两个设计点：
 * 1. 404 是业务语义（场馆不存在），直接抛 BizException，不降级；
 * 2. 其它异常（连不上、超时、5xx）降级到本地直查，并打指标。
 *    降级是过渡期的安全网，不是目标状态——真出问题时至少页面还能打开。
 */
@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.cloud.catalog-remote", havingValue = "true")
public class RemoteVenueServiceImpl implements VenueService {

    private final CatalogClient catalogClient;
    private final VenueLocalReader localReader;
    private final TicketMetrics metrics;

    @Override
    public List<VenueType> listTypes() {
        try {
            return catalogClient.types();
        } catch (Exception e) {
            return fallback("types", e, localReader::listTypes);
        }
    }

    @Override
    public VenueDetailVO detail(Long id) {
        try {
            return catalogClient.venue(id);
        } catch (FeignException.NotFound e) {
            throw new BizException(ErrorCode.NOT_FOUND, "场馆不存在或已下架");
        } catch (Exception e) {
            VenueDetailVO vo = fallback("detail", e, () -> localReader.detail(id));
            if (vo == null) {
                throw new BizException(ErrorCode.NOT_FOUND, "场馆不存在或已下架");
            }
            return vo;
        }
    }

    @Override
    public PageResult<VenueCardVO> pageByType(Integer typeId, long page, long size) {
        try {
            return catalogClient.page(typeId, page, size);
        } catch (Exception e) {
            return fallback("page", e, () -> localReader.pageByType(typeId, page, size));
        }
    }

    @Override
    public List<VenueCardVO> nearby(double x, double y, double radiusKm, Integer typeId) {
        try {
            return catalogClient.nearby(x, y, radiusKm, typeId);
        } catch (Exception e) {
            return fallback("nearby", e, () -> localReader.nearby(x, y, radiusKm, typeId));
        }
    }

    private <T> T fallback(String action, Exception e, Supplier<T> supplier) {
        log.warn("catalog 调用失败，降级本地直查, action={}, reason={}", action, e.toString());
        metrics.catalogFallback(e.getClass().getSimpleName());
        return supplier.get();
    }
}
