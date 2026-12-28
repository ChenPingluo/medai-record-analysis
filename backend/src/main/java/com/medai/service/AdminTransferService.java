package com.medai.service;

import com.medai.dto.admin.req.AssignPatientOwnerReq;
import com.medai.dto.admin.req.TransferUserDataReq;
import com.medai.dto.admin.vo.AssignPatientOwnerVO;
import com.medai.dto.admin.vo.PatientOwnershipSummaryVO;
import com.medai.dto.admin.vo.TransferUserDataVO;
import com.medai.dto.admin.vo.UserOwnershipSummaryVO;

/**
 * 医生名下在用数据批量交接及非医生遗留患者归属纠正服务接口。
 */
public interface AdminTransferService {

    /**
     * 查询指定医生名下在用与已删除患者/病历概览及冲突计数。
     *
     * @param userId 源医生用户 ID
     * @return 数据归属概览 VO
     */
    UserOwnershipSummaryVO getOwnershipSummary(Long userId);

    /**
     * 按全局锁序整批交接源医生名下在用患者与在用病历，并同事务写入批次摘要审计日志。
     *
     * @param sourceUserId 源医生用户 ID
     * @param req          交接确认请求体
     * @return 交接结果 VO
     */
    TransferUserDataVO transferData(Long sourceUserId, TransferUserDataReq req);

    /**
     * 查询单个在用患者的归属纠正概览（管理员专属，用于纠正非医生名下遗留档案）。
     *
     * @param patientId 患者 ID
     * @return 患者归属概览 VO
     */
    PatientOwnershipSummaryVO getPatientOwnershipSummary(Long patientId);

    /**
     * 按全局锁序原子纠正非医生账号名下在用患者（及同归属在用病历）的归属医生，并同事务写入审计日志。
     *
     * @param patientId 患者 ID
     * @param req       归属纠正请求体
     * @return 纠正结果 VO
     */
    AssignPatientOwnerVO assignPatientOwner(Long patientId, AssignPatientOwnerReq req);
}
