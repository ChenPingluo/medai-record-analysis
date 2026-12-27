package com.medai.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.medai.entity.MedicalRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * MedicalRecord 数据访问 Mapper（继承 MyBatis-Plus BaseMapper 提供通用 CRUD）。
 */
@Mapper
public interface MedicalRecordMapper extends BaseMapper<MedicalRecord> {

    /**
     * 按主键加行级排他锁查询未删除病历（用于修订、分析、质控处置、复核归档等跨事务一致性保护）。
     *
     * @param id 病历主键 ID
     * @return 加锁后的病历实体，不存在或已删除返回 null
     */
    @Select("SELECT * FROM medical_record WHERE id = #{id} AND deleted = 0 FOR UPDATE")
    MedicalRecord selectByIdForUpdate(@Param("id") Long id);
}
