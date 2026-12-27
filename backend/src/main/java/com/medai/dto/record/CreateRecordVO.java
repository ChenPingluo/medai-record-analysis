package com.medai.dto.record;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 新建病历响应对象（成员 B）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CreateRecordVO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 新建病历主键 ID */
    private Long recordId;
    /** 病历业务编号 */
    private String recordNo;
    /** 初始版本（v1）ID */
    private Long versionId;
    /** 初始版本号（1） */
    private Integer versionNo;
    /** 病历状态（DRAFT） */
    private String status;
}
