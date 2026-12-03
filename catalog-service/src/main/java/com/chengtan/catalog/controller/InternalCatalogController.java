package com.chengtan.catalog.controller;

import com.chengtan.catalog.service.CatalogQueryService;
import com.chengtan.catalog.session.dto.SessionVO;
import com.chengtan.catalog.support.PageResult;
import com.chengtan.catalog.venue.dto.VenueCardVO;
import com.chengtan.catalog.venue.dto.VenueDetailVO;
import com.chengtan.catalog.venue.entity.VenueType;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/**
 * 集群内部接口，前缀 /internal。
 *
 * 不返回 Result 包装：这层是服务对服务的契约，不是浏览器契约，
 * 调用方（单体）直接反序列化成自己的 DTO，少一层解包。
 */
@RestController
@RequestMapping("/internal")
@RequiredArgsConstructor
public class InternalCatalogController {

    private final CatalogQueryService catalogQueryService;

    @GetMapping("/venues/types")
    public List<VenueType> types() {
        return catalogQueryService.listTypes();
    }

    @GetMapping("/venues/{id}")
    public VenueDetailVO detail(@PathVariable("id") Long id) {
        VenueDetailVO vo = catalogQueryService.detail(id);
        if (vo == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "venue not found");
        }
        return vo;
    }

    @GetMapping("/venues")
    public PageResult<VenueCardVO> page(
            @RequestParam(value = "typeId", required = false) Integer typeId,
            @RequestParam(value = "page", defaultValue = "1") long page,
            @RequestParam(value = "size", defaultValue = "10") long size) {
        return catalogQueryService.pageByType(typeId, page, size);
    }

    @GetMapping("/venues/nearby")
    public List<VenueCardVO> nearby(
            @RequestParam("x") double x,
            @RequestParam("y") double y,
            @RequestParam(value = "radiusKm", defaultValue = "5") double radiusKm,
            @RequestParam(value = "typeId", required = false) Integer typeId) {
        return catalogQueryService.nearby(x, y, radiusKm, typeId);
    }

    @GetMapping("/sessions/{id}")
    public SessionVO session(@PathVariable("id") Long id) {
        SessionVO vo = catalogQueryService.sessionDetail(id);
        if (vo == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "session not found");
        }
        return vo;
    }

    @GetMapping("/sessions")
    public List<SessionVO> sessionsByVenue(@RequestParam("venueId") Long venueId) {
        return catalogQueryService.listSessions(venueId);
    }
}
