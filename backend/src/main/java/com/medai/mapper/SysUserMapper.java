package com.medai.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.medai.entity.SysUser;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;
import java.util.List;

/**
 * SysUser 数据访问 Mapper（继承 MyBatis-Plus BaseMapper，并补充事务行锁查询）。
 */
@Mapper
public interface SysUserMapper extends BaseMapper<SysUser> {

    /**
     * 按主键加行级排他锁查询用户（用于新建患者/病历、交接及并发写入前复核账号状态）。
     *
     * @param id 用户主键 ID
     * @return 加锁后的用户实体，不存在返回 null
     */
    @Select("SELECT * FROM sys_user WHERE id = #{id} FOR UPDATE")
    SysUser selectByIdForUpdate(@Param("id") Long id);

    /**
     * 按主键升序批量加行级排他锁查询用户（避免交接双方并发互锁死锁）。
     *
     * @param ids 用户主键集合（须非空）
     * @return 按 id 升序排列的加锁用户列表
     */
    @Select({
            "<script>",
            "SELECT * FROM sys_user WHERE id IN",
            "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>",
            "ORDER BY id ASC FOR UPDATE",
            "</script>"
    })
    List<SysUser> selectListByIdsForUpdate(@Param("ids") Collection<Long> ids);
}
