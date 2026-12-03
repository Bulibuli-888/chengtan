package com.chengtan.catalog.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.chengtan.catalog.session.dto.SessionVO;
import com.chengtan.catalog.session.entity.VenueSession;
import com.chengtan.catalog.session.mapper.VenueSessionMapper;
import com.chengtan.catalog.support.JsonCache;
import com.chengtan.catalog.support.PageResult;
import com.chengtan.catalog.venue.dto.VenueCardVO;
import com.chengtan.catalog.venue.dto.VenueDetailVO;
import com.chengtan.catalog.venue.entity.Venue;
import com.chengtan.catalog.venue.entity.VenueType;
import com.chengtan.catalog.venue.mapper.VenueMapper;
import com.chengtan.catalog.venue.mapper.VenueTypeMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.geo.Circle;
import org.springframework.data.geo.Distance;
import org.springframework.data.geo.GeoResult;
import org.springframework.data.geo.GeoResults;
import org.springframework.data.geo.Metrics;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.connection.RedisGeoCommands;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 场馆与场次的只读查询。
 *
 * 缓存键与单体完全一致，所以 Feign 开关来回切换时命中同一份缓存，不会出现两套数据。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CatalogQueryService {

    private static final String VENUE_TYPES = "cache:venue:types";
    private static final String VENUE_DETAIL = "cache:venue:detail:";
    private static final String SESSION_DETAIL = "cache:session:detail:";
    private static final String VENUE_GEO = "venue:geo:";

    private final VenueMapper venueMapper;
    private final VenueTypeMapper venueTypeMapper;
    private final VenueSessionMapper sessionMapper;
    private final StringRedisTemplate redis;
    private final JsonCache cache;

    public List<VenueType> listTypes() {
        return cache.getOrLoadList(
                VENUE_TYPES,
                VenueType.class,
                () -> venueTypeMapper.selectList(
                        new LambdaQueryWrapper<VenueType>().orderByAsc(VenueType::getSort)),
                Duration.ofHours(2));
    }

    public VenueDetailVO detail(Long id) {
        return cache.getOrLoad(
                VENUE_DETAIL + id,
                VenueDetailVO.class,
                () -> loadDetail(id),
                Duration.ofMinutes(30),
                Duration.ofMinutes(2));
    }

    private VenueDetailVO loadDetail(Long id) {
        Venue venue = venueMapper.selectById(id);
        if (venue == null || venue.getStatus() == null || venue.getStatus() != 1) {
            return null;
        }
        VenueDetailVO vo = VenueDetailVO.from(venue);
        vo.setSessions(listSessions(id));
        return vo;
    }

    public PageResult<VenueCardVO> pageByType(Integer typeId, long page, long size) {
        Page<Venue> p = new Page<>(page, size);
        LambdaQueryWrapper<Venue> query = new LambdaQueryWrapper<Venue>()
                .eq(Venue::getStatus, 1)
                .eq(typeId != null, Venue::getTypeId, typeId)
                .orderByDesc(Venue::getRating);
        venueMapper.selectPage(p, query);
        List<VenueCardVO> records = p.getRecords().stream()
                .map(VenueCardVO::from)
                .collect(Collectors.toList());
        return new PageResult<>(records, p.getTotal(), p.getCurrent(), p.getSize());
    }

    public List<VenueCardVO> nearby(double x, double y, double radiusKm, Integer typeId) {
        String geoKey = VENUE_GEO + (typeId == null ? "all" : typeId);
        Circle circle = new Circle(new Point(x, y), new Distance(radiusKm, Metrics.KILOMETERS));
        GeoResults<RedisGeoCommands.GeoLocation<String>> results = redis.opsForGeo().radius(
                geoKey,
                circle,
                RedisGeoCommands.GeoRadiusCommandArgs.newGeoRadiusArgs()
                        .includeDistance()
                        .sortAscending()
                        .limit(50));
        if (results == null || results.getContent().isEmpty()) {
            return List.of();
        }

        Map<Long, Double> distanceMap = new LinkedHashMap<>();
        for (GeoResult<RedisGeoCommands.GeoLocation<String>> result : results.getContent()) {
            distanceMap.put(Long.valueOf(result.getContent().getName()),
                    Math.round(result.getDistance().getValue() * 100.0) / 100.0);
        }
        if (distanceMap.isEmpty()) {
            return List.of();
        }

        Set<Long> ids = distanceMap.keySet();
        Map<Long, Venue> venueMap = venueMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(Venue::getId, v -> v));

        List<VenueCardVO> list = new ArrayList<>(distanceMap.size());
        for (Map.Entry<Long, Double> entry : distanceMap.entrySet()) {
            Venue venue = venueMap.get(entry.getKey());
            if (venue == null || venue.getStatus() == null || venue.getStatus() != 1) {
                continue;
            }
            VenueCardVO vo = VenueCardVO.from(venue);
            vo.setDistance(entry.getValue());
            list.add(vo);
        }
        return list;
    }

    public SessionVO sessionDetail(Long id) {
        return cache.getOrLoad(
                SESSION_DETAIL + id,
                SessionVO.class,
                () -> {
                    VenueSession session = sessionMapper.selectById(id);
                    return session == null ? null : SessionVO.from(session);
                },
                Duration.ofSeconds(30),
                Duration.ofSeconds(5));
    }

    public List<SessionVO> listSessions(Long venueId) {
        List<VenueSession> sessions = sessionMapper.selectList(
                new LambdaQueryWrapper<VenueSession>()
                        .eq(VenueSession::getVenueId, venueId)
                        .in(VenueSession::getStatus, 0, 1, 2)
                        .ge(VenueSession::getSessionDate, LocalDate.now())
                        .orderByAsc(VenueSession::getSessionDate)
                        .orderByAsc(VenueSession::getStartTime));
        return sessions.stream().map(SessionVO::from).collect(Collectors.toList());
    }
}
