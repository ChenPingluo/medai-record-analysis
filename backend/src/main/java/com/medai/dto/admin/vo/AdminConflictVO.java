package com.medai.dto.admin.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 后台管理端 409 业务冲突结构化载荷（供前端按 conflictType 精确决策）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AdminConflictVO {

    /**
     * 冲突类型编码：
     * 回收站：ALREADY_RESTORED / ANALYSIS_UNRESOLVED / PATIENT_DELETED / OWNER_MISMATCH / OWNER_ROLE_CHANGED / OWNER_UNAVAILABLE / STALE_OWNER；
     * 数据交接与归属纠正：CROSS_DEPARTMENT / ANALYZING / OWNERSHIP_CONFLICT / STALE_PREVIEW / HAS_ACTIVE_DATA / OWNER_IS_DOCTOR。
     */
    private String conflictType;
    /** 病历交接后恢复冲突时的患者当前归属医生 ID */
    private Long currentOwnerId;
    /** 病历交接后恢复冲突时的患者当前归属医生姓名 */
    private String currentOwnerName;
    /** 交接冲突时受影响的病历数量（不适用时为 null） */
    private Long conflictCount;

    /** 构建仅包含冲突类型的响应体。 */
    public static AdminConflictVO of(String conflictType) {
        return new AdminConflictVO(conflictType, null, null, null);
    }

    /** 构建携带受影响数量的交接冲突响应体。 */
    public static AdminConflictVO ofCount(String conflictType, Long conflictCount) {
        return new AdminConflictVO(conflictType, null, null, conflictCount);
    }

    /** 构建携带当前归属医生的恢复冲突响应体。 */
    public static AdminConflictVO ofOwner(String conflictType, Long currentOwnerId, String currentOwnerName) {
        return new AdminConflictVO(conflictType, currentOwnerId, currentOwnerName, null);
    }
}
