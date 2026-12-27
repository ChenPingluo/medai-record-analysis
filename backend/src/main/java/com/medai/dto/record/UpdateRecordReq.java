package com.medai.dto.record;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.constraints.NotBlank;
import java.io.IOException;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDate;

/**
 * 修改病历请求参数（成员 B）。
 *
 * <p>原文 SHA-256 变化时生成新版本并置状态为 DRAFT；未变化时仅更新元数据。</p>
 */
@Data
public class UpdateRecordReq implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 就诊科室 */
    @NotBlank(message = "就诊科室不能为空")
    @Size(max = 50, message = "就诊科室长度不能超过50个字符")
    private String department;

    /** 就诊类型：OUTPATIENT / INPATIENT / EMERGENCY */
    @Pattern(regexp = "^(OUTPATIENT|INPATIENT|EMERGENCY)$", message = "就诊类型取值不合法")
    private String visitType;

    /** 就诊日期 */
    @NotNull(message = "请选择就诊日期")
    private LocalDate visitDate;

    /** 病历标题 */
    @NotBlank(message = "病历标题不能为空")
    @Size(max = 120, message = "病历标题长度不能超过120个字符")
    private String title;

    /** 病历原文 */
    @NotBlank(message = "病历原文不能为空")
    private String rawContent;

    /** 来源：MANUAL / FILE_UPLOAD */
    private String sourceType;

    /** 上传原文件名 */
    @Size(max = 255, message = "文件名长度不能超过255个字符")
    private String fileName;

    /** 本次修订说明 */
    @Size(max = 255, message = "修订说明长度不能超过255个字符")
    private String changeNote;

    /**
     * 编辑基准版本 ID（必填正整数，即打开编辑页时的 currentVersionId，用于乐观并发冲突检测）。
     * 缺失或非正整数返回 400；服务端加锁后核对与数据库当前最新版本不一致返回 409。
     */
    @NotNull(message = "缺少编辑基准版本ID（expectedVersionId）")
    @Positive(message = "编辑基准版本ID必须为正整数")
    @JsonDeserialize(using = VersionIdDeserializer.class)
    private Long expectedVersionId;

    /** 只接受 JSON 整数，避免 Jackson 在校验前将小数截断为已有版本号。 */
    public static final class VersionIdDeserializer extends JsonDeserializer<Long> {
        @Override
        public Long deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            if (!parser.hasToken(JsonToken.VALUE_NUMBER_INT)) {
                return context.reportInputMismatch(Long.class, "expectedVersionId 必须为整数");
            }
            return parser.getLongValue();
        }
    }

    /** 编辑基准科室（必填） */
    @NotBlank(message = "缺少原始科室")
    private String expectedDepartment;

    /** 编辑基准就诊类型（必填） */
    @NotBlank(message = "缺少原始就诊类型")
    private String expectedVisitType;

    /** 编辑基准就诊日期（必填） */
    @NotNull(message = "缺少原始就诊日期")
    private LocalDate expectedVisitDate;

    /** 编辑基准标题（必填） */
    @NotBlank(message = "缺少原始标题")
    private String expectedTitle;
}
