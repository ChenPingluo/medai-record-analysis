package com.medai.dto.admin.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 医生在用数据批量交接结果 VO。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TransferUserDataVO {

    /** 源医生 ID */
    private Long sourceUserId;
    /** 源医生姓名 */
    private String sourceUserName;
    /** 目标医生 ID */
    private Long targetUserId;
    /** 目标医生姓名 */
    private String targetUserName;
    /** 实际交接患者数 */
    private Integer transferredPatientCount;
    /** 实际交接病历数 */
    private Integer transferredRecordCount;
}
