package com.medai.service;

import com.medai.common.result.PageResult;
import com.medai.dto.record.CreateRecordReq;
import com.medai.dto.record.CreateRecordVO;
import com.medai.dto.record.RecordDetailVO;
import com.medai.dto.record.RecordListItemVO;
import com.medai.dto.record.RecordVersionVO;
import com.medai.dto.record.UpdateRecordReq;
import com.medai.dto.record.UpdateRecordVO;

import java.util.List;

/**
 * 病历与版本管理业务接口（成员 B）。
 *
 * <p>负责病历多条件分页、创建（含 v1 版本）、修改（按 SHA-256 去重生成新版本）、软删除及版本追溯。</p>
 */
public interface MedicalRecordService {

    /**
     * 多条件分页查询病历列表（非管理员仅返回本人作为主管医生的病历）。
     *
     * @param pageNum    页码
     * @param pageSize   每页条数
     * @param keyword    关键字（病历号 / 标题 / 患者姓名）
     * @param department 科室（精确匹配）
     * @param status     病历状态
     * @param riskLevel  风险等级
     * @param patientId  患者 ID
     * @return 病历分页结果
     */
    PageResult<RecordListItemVO> pageRecords(Long pageNum, Long pageSize, String keyword,
                                            String department, String status, String riskLevel, Long patientId);

    /**
     * 新建病历并在同一事务内创建 v1 版本记录。
     *
     * @param req 新建病历参数
     * @return 新建结果（recordId、recordNo、versionId、versionNo、status）
     */
    CreateRecordVO createRecord(CreateRecordReq req);

    /**
     * 查询病历详情（含当前版本原文、元数据与脱敏患者摘要）。
     *
     * @param id 病历 ID
     * @return 病历详情 VO
     */
    RecordDetailVO getRecord(Long id);

    /**
     * 修改病历：原文 SHA-256 变化则新增版本并置状态 DRAFT，未变化则仅更新元数据。
     *
     * @param id  病历 ID
     * @param req 修改参数
     * @return 修改结果（含 versionCreated 标识）
     */
    UpdateRecordVO updateRecord(Long id, UpdateRecordReq req);

    /**
     * 软删除病历（仅逻辑删除主表记录）。
     *
     * @param id 病历 ID
     */
    void deleteRecord(Long id);

    /**
     * 查询病历全部历史版本（按版本号倒序，附最新报告信息）。
     *
     * @param id 病历 ID
     * @return 版本列表
     */
    List<RecordVersionVO> listVersions(Long id);

    /**
     * 按版本 ID 查询单个版本完整原文（需通过所属病历归属校验）。
     *
     * @param versionId 版本 ID
     * @return 版本详情 VO
     */
    RecordVersionVO getVersion(Long versionId);
}
