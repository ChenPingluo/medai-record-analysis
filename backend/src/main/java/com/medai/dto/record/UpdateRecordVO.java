package com.medai.dto.record;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 修改病历响应对象（成员 B）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class UpdateRecordVO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 病历主键 ID */
    private Long recordId;
    /** 保存后指向的版本 ID */
    private Long versionId;
    /** 保存后指向的版本号 */
    private Integer versionNo;
    /** 本次是否生成了新版本 */
    private Boolean versionCreated;
    /** 保存后病历状态 */
    private String status;
}
