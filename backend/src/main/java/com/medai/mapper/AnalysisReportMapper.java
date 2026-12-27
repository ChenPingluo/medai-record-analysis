package com.medai.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.medai.entity.AnalysisReport;
import org.apache.ibatis.annotations.Mapper;

/**
 * AnalysisReport 数据访问 Mapper（继承 MyBatis-Plus BaseMapper 提供通用 CRUD）。
 */
@Mapper
public interface AnalysisReportMapper extends BaseMapper<AnalysisReport> {
}
