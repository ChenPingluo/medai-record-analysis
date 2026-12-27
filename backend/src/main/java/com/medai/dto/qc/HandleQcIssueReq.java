package com.medai.dto.qc;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;

/**
 * 质控问题处置请求 DTO（成员 D）。
 *
 * <p>处置状态仅允许 CONFIRMED（已确认）/ IGNORED（已忽略）/ FIXED（已修订）。</p>
 */
@Data
public class HandleQcIssueReq implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 处置状态：CONFIRMED / IGNORED / FIXED */
    @NotBlank(message = "处置状态不能为空")
    @Pattern(regexp = "^(CONFIRMED|IGNORED|FIXED)$", message = "处置状态仅支持 CONFIRMED/IGNORED/FIXED")
    private String handleStatus;

    /** 处置说明备注（可选，最长 300 字） */
    @Size(max = 300, message = "处置备注最长300字")
    private String handleNote;
}
