package com.medai.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.medai.entity.SysUser;
import org.apache.ibatis.annotations.Mapper;

/**
 * SysUser 数据访问 Mapper（继承 MyBatis-Plus BaseMapper 提供通用 CRUD）。
 */
@Mapper
public interface SysUserMapper extends BaseMapper<SysUser> {
}
