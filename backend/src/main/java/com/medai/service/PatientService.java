package com.medai.service;

import com.medai.common.result.PageResult;
import com.medai.dto.patient.CreatePatientReq;
import com.medai.dto.patient.PatientVO;
import com.medai.dto.patient.UpdatePatientReq;
import com.medai.dto.record.RecordListItemVO;

import java.util.List;

/**
 * 患者档案业务接口（成员 B：患者与病历管理）。
 *
 * <p>负责患者分页、详情、新建、修改、软删除保护及患者名下历史病历查询，并严格校验数据归属。</p>
 */
public interface PatientService {

    /**
     * 分页查询患者列表（非管理员仅返回本人建档患者，手机号与身份证自动脱敏）。
     *
     * @param pageNum   页码（默认 1）
     * @param pageSize  每页条数（默认 10，最大 100）
     * @param keyword   关键字（模糊匹配姓名 / 编号 / 手机号，可为空）
     * @return 患者分页结果
     */
    PageResult<PatientVO> pagePatients(Long pageNum, Long pageSize, String keyword);

    /**
     * 查询患者详情（含脱敏字段与名下病历数）。
     *
     * @param id 患者 ID
     * @return 患者详情 VO
     * @throws com.medai.common.exception.BusinessException 404 患者不存在；403 越权访问
     */
    PatientVO getPatient(Long id);

    /**
     * 新建患者档案，自动生成患者编号并绑定当前登录人为建档医生。
     *
     * @param req 新建患者参数
     * @return 新建成功的患者 VO（脱敏）
     */
    PatientVO createPatient(CreatePatientReq req);

    /**
     * 修改患者档案（脱敏手机号/身份证不覆盖原值）。
     *
     * @param id  患者 ID
     * @param req 修改参数
     * @return 修改后的患者 VO（脱敏）
     */
    PatientVO updatePatient(Long id, UpdatePatientReq req);

    /**
     * 软删除患者档案（存在关联未删除病历时抛 409 禁止删除）。
     *
     * @param id 患者 ID
     */
    void deletePatient(Long id);

    /**
     * 查询指定患者名下的历史病历简要列表（按就诊日期与 ID 倒序）。
     *
     * @param id 患者 ID
     * @return 病历列表项 VO 集合
     */
    List<RecordListItemVO> listPatientRecords(Long id);
}
