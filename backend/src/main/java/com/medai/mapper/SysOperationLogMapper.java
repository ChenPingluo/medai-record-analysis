package com.medai.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.medai.entity.SysOperationLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * SysOperationLog 数据访问 Mapper（继承 MyBatis-Plus BaseMapper 提供通用 CRUD）。
 */
@Mapper
public interface SysOperationLogMapper extends BaseMapper<SysOperationLog> {
}
