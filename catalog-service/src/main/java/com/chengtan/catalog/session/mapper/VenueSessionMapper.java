package com.chengtan.catalog.session.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chengtan.catalog.session.entity.VenueSession;
import org.apache.ibatis.annotations.Mapper;

/**
 * catalog 服务只做只读查询，不提供 selectForUpdate。
 * 加锁写场的场次操作（改签、扣库存）仍留在单体，避免把写链路拆散。
 */
@Mapper
public interface VenueSessionMapper extends BaseMapper<VenueSession> {
}
