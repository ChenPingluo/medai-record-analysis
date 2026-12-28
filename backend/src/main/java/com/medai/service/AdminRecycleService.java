package com.medai.service;

import com.medai.common.result.PageResult;
import com.medai.dto.admin.vo.DeletedPatientVO;
import com.medai.dto.admin.vo.DeletedRecordVO;
import com.medai.dto.admin.vo.RestoreResultVO;

/**
 * 后台数据回收站服务接口（绕过逻辑删除分页查询与安全一致性恢复）。
 */
public interface AdminRecycleService {

    /**
     * 分页查询已逻辑删除患者（手机号与身份证号默认脱敏）。
     *
     * @param pageNum  页码（从 1 开始）
     * @param pageSize 每页大小（1~100）
     * @param keyword  模糊关键字（患者编号 / 姓名 / 手机号）
     * @return 分页结果
     */
    PageResult<DeletedPatientVO> pageDeletedPatients(Long pageNum, Long pageSize, String keyword);

    /**
     * 恢复已逻辑删除患者（不级联恢复病历）。
     *
     * @param id 患者主键 ID
     * @return 恢复结果（含归属医生停用提醒）
     */
    default RestoreResultVO restorePatient(Long id) {
        return restorePatient(id, null);
    }

    /**
     * 按全局锁序（用户 → 患者）恢复已逻辑删除患者（不级联恢复病历）。
     * 当原归属账号已变更为非医生角色（如升为管理员）时，支持管理员指定接管启用医生后恢复。
     *
     * @param id             患者主键 ID
     * @param targetDoctorId 可选接管医生 ID（仅原归属账号已非 DOCTOR 角色时允许传入）
     * @return 恢复结果（含归属医生停用提醒）
     */
    RestoreResultVO restorePatient(Long id, Long targetDoctorId);

    /**
     * 分页查询已逻辑删除病历（含患者删除状态标记）。
     *
     * @param pageNum  页码（从 1 开始）
     * @param pageSize 每页大小（1~100）
     * @param keyword  模糊关键字（病历编号 / 标题 / 患者姓名）
     * @return 分页结果
     */
    PageResult<DeletedRecordVO> pageDeletedRecords(Long pageNum, Long pageSize, String keyword);

    /**
     * 按全局锁序（用户 → 患者 → 病历）恢复已逻辑删除病历。
     *
     * @param id                病历主键 ID
     * @param restorePatient    当所属患者已删时是否联带恢复患者
     * @param confirmedDoctorId 当病历与患者归属不一致时管理员确认的接收医生 ID（必须等于患者当前归属）
     * @return 恢复结果（含联带恢复标志与停用提醒）
     */
    RestoreResultVO restoreRecord(Long id, boolean restorePatient, Long confirmedDoctorId);
}
