package com.medai.dto.admin.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 数据回收站恢复结果 VO（含原归属医生停用提醒）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class RestoreResultVO {

    /** 患者 ID */
    private Long patientId;
    /** 病历 ID（单独恢复患者时为 null） */
    private Long recordId;
    /** 本次是否执行了患者恢复 */
    private Boolean patientRestored;
    /** 恢复后的当前归属医生 ID */
    private Long ownerId;
    /** 归属医生是否处于停用状态 */
    private Boolean ownerDisabled;
    /** 停用提醒文案（正常时为 null） */
    private String warning;
}
