package com.chengtan.venue.service.impl;

import com.chengtan.cloud.VenueLocalReader;
import com.chengtan.common.PageResult;
import com.chengtan.venue.dto.VenueCardVO;
import com.chengtan.venue.dto.VenueDetailVO;
import com.chengtan.venue.entity.VenueType;
import com.chengtan.venue.service.VenueService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 本地直查实现：app.cloud.catalog-remote=false 时生效。
 *
 * 它同时是 P2 的回滚通道——把环境变量 CATALOG_REMOTE 设为 false，
 * 整个调用链就回到单体内部，不依赖 catalog 服务，也不用改代码。
 */
@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.cloud.catalog-remote", havingValue = "false", matchIfMissing = true)
public class VenueServiceImpl implements VenueService {

    private final VenueLocalReader localReader;

    @Override
    public List<VenueType> listTypes() {
        return localReader.listTypes();
    }

    @Override
    public VenueDetailVO detail(Long id) {
        return localReader.detail(id);
    }

    @Override
    public PageResult<VenueCardVO> pageByType(Integer typeId, long page, long size) {
        return localReader.pageByType(typeId, page, size);
    }

    @Override
    public List<VenueCardVO> nearby(double x, double y, double radiusKm, Integer typeId) {
        return localReader.nearby(x, y, radiusKm, typeId);
    }
}
