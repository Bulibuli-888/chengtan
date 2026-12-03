package com.chengtan.cloud;

import com.chengtan.common.PageResult;
import com.chengtan.session.dto.SessionVO;
import com.chengtan.venue.dto.VenueCardVO;
import com.chengtan.venue.dto.VenueDetailVO;
import com.chengtan.venue.entity.VenueType;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/**
 * chengtan-catalog 的 Feign 客户端。
 *
 * 用服务名而不是固定 URL：实例地址由 Nacos 提供，catalog 扩容或换端口不需要改配置。
 * 超时在 application.yaml 的 spring.cloud.openfeign.client.config.default 里统一配置。
 */
@FeignClient(
        name = "chengtan-catalog",
        path = "/internal",
        configuration = InternalTokenFeignConfig.class)
public interface CatalogClient {

    @GetMapping("/venues/types")
    List<VenueType> types();

    @GetMapping("/venues/{id}")
    VenueDetailVO venue(@PathVariable("id") Long id);

    @GetMapping("/venues")
    PageResult<VenueCardVO> page(@RequestParam(value = "typeId", required = false) Integer typeId,
                                 @RequestParam("page") long page,
                                 @RequestParam("size") long size);

    @GetMapping("/venues/nearby")
    List<VenueCardVO> nearby(@RequestParam("x") double x,
                             @RequestParam("y") double y,
                             @RequestParam("radiusKm") double radiusKm,
                             @RequestParam(value = "typeId", required = false) Integer typeId);

    @GetMapping("/sessions/{id}")
    SessionVO session(@PathVariable("id") Long id);

    @GetMapping("/sessions")
    List<SessionVO> sessionsByVenue(@RequestParam("venueId") Long venueId);
}
