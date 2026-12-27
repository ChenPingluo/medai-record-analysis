package com.medai.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.medai.entity.PatientInfo;
import org.apache.ibatis.annotations.Mapper;

/**
 * PatientInfo 数据访问 Mapper（继承 MyBatis-Plus BaseMapper 提供通用 CRUD）。
 */
@Mapper
public interface PatientInfoMapper extends BaseMapper<PatientInfo> {
}
