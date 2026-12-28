package com.medai.common.util;

import com.medai.common.exception.BusinessException;
import jakarta.validation.ConstraintViolationException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.util.StringUtils;
import org.springframework.validation.BindException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 操作日志异常摘要安全脱敏与输出过滤工具（防病历原文、身份信息、密钥及堆栈外泄）。
 *
 * <p>双层严格白名单防护（修复 R01 / F02，禁止使用 startsWith / contains 放行自由文本）：
 * 1. 写入侧（{@link #summarizeThrowable} / {@link #summarizeBusinessResult}）：
 *    未知系统/数据库/运行时异常仅保留异常类名与 requestId；已知参数校验异常使用固定安全提示；
 *    业务异常与失败响应仅在完整匹配固定安全文案或严格参数模板时保留，否则统一降级为「业务异常[code=xxx] (requestId=...)」。
 * 2. 输出侧（{@link #sanitizeForOutput}）：操作日志列表、管理总控台异常速览与日志 Excel 导出共用本方法，
 *    历史存量异常行仅允许完整匹配固定消息或严格限定参数格式的模板，其余（含前缀/短语混入自由文本）统一返回脱敏占位符。</p>
 */
public final class LogErrorSanitizer {

    private static final int MAX_SAFE_BUSINESS_LEN = 120;

    /** 安全 requestId 合法字符约束（防止异常 requestId 注入自由文本或破坏占位符幂等性） */
    private static final Pattern SAFE_REQUEST_ID_PATTERN = Pattern.compile("^[A-Za-z0-9_\\-.]{1,64}$");

    /** 11 位中国大陆手机号（独立数字边界） */
    private static final Pattern MOBILE_PATTERN = Pattern.compile("(?<!\\d)1[3-9]\\d{9}(?!\\d)");
    /** 15~18 位身份证/证件号（末位支持 X/x） */
    private static final Pattern ID_CARD_PATTERN = Pattern.compile("(?<!\\d)\\d{15,18}[\\dXx]?(?!\\d)");
    /** 带分隔符的 11 位手机号或固定电话 / 证件标签 */
    private static final Pattern LABELED_PII_PATTERN = Pattern.compile(
            "(?:手机号|联系电话|电话|身份证号?|证件号|住址|家庭地址|邮箱)\\s*[:：=]?\\s*[^\\s，,。；;]{4,}");
    /** 密钥、Bearer Token、JWT 片段 */
    private static final Pattern SECRET_PATTERN = Pattern.compile(
            "(?i)(?:sk-[a-z0-9_\\-]{8,}|bearer\\s+[a-z0-9._\\-]{8,}|eyJ[a-z0-9_\\-]{10,}\\.[a-z0-9_\\-]{10,})");
    /** SQL / 堆栈 / 内部包名特征 */
    private static final Pattern TECHNICAL_DUMP_PATTERN = Pattern.compile(
            "(?i)(?:java\\.|javax\\.|jakarta\\.|org\\.springframework\\.|com\\.mysql\\.|org\\.apache\\.|"
                    + "###\\s*error|sqlstate|duplicate\\s+entry|data\\s+truncation|nested\\s+exception|"
                    + "cause\\s*:|badsqlgrammar|syntax\\s+error|\\bat\\s+[a-z0-9_]+\\.[a-z0-9_]+|"
                    + "\\bselect\\s+.+\\s+from\\b|\\binsert\\s+into\\b|\\bupdate\\s+\\w+\\s+set\\b|\\bdelete\\s+from\\b)");
    /** 临床病历结构化字段前缀与典型病历片段特征 */
    private static final Pattern CLINICAL_SNIPPET_PATTERN = Pattern.compile(
            "(?i)(?:(?:主诉|现病史|既往史|过敏史|个人史|家族史|体格检查|查体|辅助检查|初步诊断|临床诊断|"
                    + "鉴别诊断|诊疗计划|治疗方案|处理意见|处方|医嘱|入院记录|出院小结|门诊病历|病历原文|"
                    + "病历内容|患者姓名|rawContent|raw_content|patient_info|medical_record|id_card)\\s*[:：=])"
                    + "|(?:(?:男|女)[，,、\\s]*\\d{1,3}\\s*岁)"
                    + "|(?:\\d{2,3}\\s*/\\s*\\d{2,3}\\s*(?:mmhg|毫米汞柱))"
                    + "|(?:(?:体温|心率|血压|脉搏|呼吸)\\s*[:：]?\\s*\\d)"
                    + "|(?:(?<![a-z])(?:bp|hr|spo2)\\s*[:：]?\\s*\\d)");

    /**
     * 完整匹配（Exact Match）固定安全业务文案集合（严禁模糊 contains / startsWith）。
     * 涵盖全系统所有静态 BusinessException 与全局异常处理器的固定提示。
     */
    private static final Set<String> EXACT_SAFE_MESSAGES = Set.of(
            // 鉴权与权限
            "需要管理员权限",
            "登录已过期或未登录",
            "未登录或登录已过期",
            "账号已被禁用或不存在，请重新登录",
            "账号已被禁用，请重新登录",
            "账号已被禁用，请联系管理员",
            "账号已被禁用或不存在，本次分析结果已丢弃",
            "用户名或密码错误",
            "原密码不正确",
            "无权访问该数据",
            "无权访问该患者档案",
            "医生账号不能为其他医生建档",
            // 公共参数与系统错误
            "参数校验失败",
            "请求参数格式错误: 请求体缺失或 JSON 格式非法",
            "文件大小超过 10MB 限制",
            "系统异常，请稍后重试",
            "生成操作日志 Excel 文件失败",
            "生成全院质控汇总 Excel 文件失败",
            // 用户管理
            "用户不存在",
            "用户 ID 必须为正整数",
            "用户名已存在",
            "角色只能为 ADMIN 或 DOCTOR",
            "不能修改当前登录管理员自身的角色",
            "状态只能为0或1",
            "不能禁用当前登录的管理员账号",
            "仅医生账号支持查看交接数据概览",
            // 患者与病历管理
            "患者不存在",
            "患者 ID 必须为正整数",
            "接管医生 ID 必须为正整数",
            "归属医生 ID 必须为正整数",
            "管理员新建患者时必须指定归属医生",
            "指定的归属医生不存在或未启用，请重新选择",
            "该患者存在关联病历，无法删除",
            "系统繁忙，患者编号生成冲突，请稍后重试",
            "系统繁忙，病历编号生成冲突，请稍后重试",
            "病历不存在",
            "病历 ID 必须为正整数",
            "关联病历不存在",
            "关联患者不存在或已删除",
            "所属患者不存在",
            "病历版本不存在",
            "病历当前版本不存在",
            "所选版本不属于当前病历",
            "该病历暂无可用版本内容，无法发起问答",
            "来源类型取值不合法",
            "缺少有效的编辑基准版本ID（expectedVersionId）",
            "请提交打开编辑页时的完整病历基础信息",
            "病历关联患者已变更，请刷新后重试",
            "患者归属在提交期间发生变化，请刷新后重试",
            "该患者当前归属非启用状态的医生，无法代录病历，请先调整患者归属",
            "病历正在分析中，请稍后再编辑",
            "病历正在分析中，请稍后再删除",
            "病历已被其他页面或操作更新（当前最新版本已变更），请先对比最新正文后再保存",
            "病历已被其他页面或操作更新（病历基础信息已变更），请先对比最新内容后再保存",
            "病历状态或版本已变更，请刷新后重试",
            // 文件解析
            "上传文件不能为空",
            "文件大小不能超过 10MB",
            "文件读取失败，请重新上传",
            "仅支持 .txt、.pdf、.docx 格式的病历文件",
            "未提取到有效文字（可能是图片扫描版PDF），请手动粘贴文本或上传文字版文档",
            "PDF 文件解析失败，请确认文件未损坏或加密码保护",
            "Word 文档解析失败，请确认文件未损坏且为 .docx 格式",
            // Prompt / DeepSeek / 智能分析 / 问答
            "Prompt 模板不存在",
            "模板名称与提示词内容不能为空",
            "该模板已停用，无法设为默认",
            "所选 Prompt 模板不存在或已停用",
            "提问内容不能为空",
            "提问内容最长500字",
            "AI分析返回为空，请稍后重试",
            "仅支持对病历当前最新版本发起分析，请切换至最新版本",
            "该病历正在分析中，请勿重复提交",
            "该版本已存在分析报告，是否确认重新分析？",
            "病历已删除或关联患者异常，本次分析结果已丢弃，请刷新后重试",
            "关联患者已删除或不存在，本次分析结果已丢弃，请刷新后重试",
            "病历版本或状态已变更，本次分析结果已丢弃，请基于最新版本重新分析",
            "病历关联患者已变更，本次分析结果已丢弃，请刷新后重试",
            "病历版本或状态已变更，本次分析结果已回滚",
            "AI返回内容为空，请重试",
            "AI返回非有效JSON格式，请重试",
            "AI返回JSON解析失败，请重试",
            "AI返回内容缺失关键摘要，请重试",
            "AI返回内容缺失风险等级（riskLevel），请重试",
            "AI返回风险等级非法（仅允许 LOW/MEDIUM/HIGH），请重试",
            "AI 分析结果 JSON 序列化失败，请重试",
            "DeepSeek 返回空响应，请稍后重试",
            "DeepSeek 响应解析失败，请稍后重试",
            "DeepSeek 返回结果缺少 choices，请稍后重试",
            "DeepSeek 返回内容为空，请稍后重试",
            "DeepSeek 响应超时，请稍后重试",
            "DeepSeek 接口调用失败，请检查 API Key 或额度",
            "DeepSeek 接口调用失败，请稍后重试",
            "未配置 DeepSeek API Key（环境变量 DEEPSEEK_API_KEY），请配置后重试或开启 Mock 模式",
            // 质控与人工复核
            "分析报告不存在",
            "质控问题不存在",
            "质控问题状态已变更，请刷新后重试",
            "尚有未处理的严重(HIGH)质控缺陷，请先处置后再归档",
            "人工修正内容格式不正确，无法序列化为 JSON",
            "该报告状态或版本已变更，不可重复提交，请刷新后重试",
            "病历版本或状态已变更，本次复核已回滚，请刷新后重试",
            "分析报告与病历关联已变更，请刷新后重试",
            "该报告已被新版本替代，不可再处置质控项",
            "该报告已被新版本替代，请复核最新报告",
            "该报告已完成复核归档（只读），不可再处置质控项",
            "该报告已完成复核归档（只读），不可重复提交或修改",
            "当前报告状态不允许处置质控项",
            "当前报告状态不允许复核归档",
            "该报告对应历史病历版本（只读），不可再处置质控项",
            "该报告对应历史病历版本，不可复核归档，请复核当前最新版本报告",
            "该报告已非当前病历最新有效报告（只读），不可再处置质控项",
            "该报告已非当前病历最新有效报告，请复核最新报告",
            "当前病历状态已变更，暂不可处置质控项",
            "当前病历状态已变更，无法提交复核归档",
            // 数据回收站
            "该患者当前未处于删除状态",
            "患者归属账号已变化，请刷新后重试",
            "原归属账号仍为医生角色，禁止恢复时更改归属",
            "该患者已被其他管理员恢复",
            "原归属账号已变更为非医生角色，请指定一名启用医生接管后恢复",
            "指定的接管医生不存在或未启用，请重新选择",
            "该患者状态已变化，请刷新后重试",
            "确认医生 ID 必须为正整数",
            "病历所属患者已变化，请刷新后重试",
            "该病历当前未处于删除状态",
            "该病历存在未结清的分析中状态，请在维护窗口确认旧任务结束后处理再恢复",
            "所属患者已删除，请确认是否联带恢复患者",
            "患者当前归属医生已变化，请刷新后重新确认",
            "患者当前归属为非医生账号，请先处理患者归属后再恢复",
            "原归属账号已变更为非医生角色，请指定一名启用医生接管后联带恢复",
            "患者状态已变化，请刷新后重试",
            "病历状态已变化，请刷新后重试",
            "该病历原主管医生与患者当前归属医生不一致，请确认随患者转交",
            "患者当前归属医生不可用，请先处理患者归属后再恢复",
            "写入回收站恢复审计日志失败",
            // 数据交接与患者归属纠正
            "源医生账号不存在",
            "接收医生账号不存在",
            "交接双方必须均为医生角色（DOCTOR）",
            "接收医生必须为启用状态",
            "源医生名下患者在提交期间发生变化，请刷新预览后重试",
            "源医生名下在用数据数量已变化，请刷新预览后重新确认",
            "该医生名下暂无可交接的在用患者或病历",
            "跨科室或科室信息缺失交接需要二次确认",
            "患者交接更新数量不匹配，事务已回滚",
            "病历交接更新数量不匹配，事务已回滚",
            "源医生 ID 必须为正整数",
            "接收医生 ID 必须为正整数",
            "源医生与接收医生不能为同一人",
            "交接原因仅允许：离职、调岗、停用、其他",
            "预览患者数量不能为负数",
            "预览病历数量不能为负数",
            "交接审计摘要超出长度限制",
            "写入交接审计摘要日志失败，事务已回滚",
            "原归属账号 ID 必须为正整数",
            "预览在用病历数量不能为负数",
            "纠正原因仅允许：历史归属纠正、建档纠正、其他",
            "该患者已删除，请前往数据回收站恢复并指定接管医生",
            "患者当前归属已变化，请刷新后重试",
            "仅允许纠正非医生账号名下的在用患者归属，医生名下档案请通过用户管理数据交接处理",
            "该患者名下待同步纠正的在用病历数量已变化，请刷新后重试",
            "患者归属纠正更新数量不匹配，事务已回滚",
            "病历归属纠正更新数量不匹配，事务已回滚",
            "归属纠正审计摘要超出长度限制",
            "写入归属纠正审计日志失败，事务已回滚",
            "写入代建患者审计日志失败，事务已回滚"
    );

    /**
     * 严格参数格式模板（整串 matches 校验，占位符仅允许纯数字、标准 HTTP 状态码或受限 ASCII 标识符，严禁自由文本）。
     */
    private static final List<Pattern> STRICT_SAFE_TEMPLATES = List.of(
            Pattern.compile("^系统异常\\[[A-Za-z][A-Za-z0-9_$]{0,80}\\] \\(requestId=[A-Za-z0-9_\\-.]{1,64}\\)$"),
            Pattern.compile("^业务异常\\[code=\\d{3}\\] \\(requestId=[A-Za-z0-9_\\-.]{1,64}\\)$"),
            Pattern.compile("^异常详情已脱敏 \\(requestId=[A-Za-z0-9_\\-.]{1,64}\\)$"),
            Pattern.compile("^参数校验失败 \\(requestId=[A-Za-z0-9_\\-.]{1,64}\\)$"),
            Pattern.compile("^请求参数格式错误 \\(requestId=[A-Za-z0-9_\\-.]{1,64}\\)$"),
            Pattern.compile("^上传文件超出大小限制 \\(requestId=[A-Za-z0-9_\\-.]{1,64}\\)$"),
            Pattern.compile("^DeepSeek 接口调用失败（HTTP [1-5]\\d{2}），请检查 API Key 或额度$"),
            Pattern.compile("^存在 \\d{1,9} 份归属异常冲突病历，请先核对处理后再交接$"),
            Pattern.compile("^存在 \\d{1,9} 份分析中病历，请等待分析结束后再交接$"),
            Pattern.compile("^该医生名下仍有 \\d{1,9} 名在用患者、\\d{1,9} 份在用病历，请先完成数据交接后再变更角色$"),
            Pattern.compile("^该患者存在 \\d{1,9} 份非原归属负责的在用病历，请先核对处理后再纠正归属$"),
            Pattern.compile("^该患者存在 \\d{1,9} 份分析中病历，请等待分析结束后再纠正归属$"),
            Pattern.compile("^请求参数格式错误: 缺少必需参数 [A-Za-z][A-Za-z0-9_]{0,63}$"),
            Pattern.compile("^请求参数格式错误: 参数 [A-Za-z][A-Za-z0-9_]{0,63} 类型不匹配$")
    );

    private LogErrorSanitizer() {
    }

    /**
     * 写入侧：根据异常类型和业务码生成安全摘要。
     *
     * <p>已知参数类异常映射为固定提示；业务异常仅完整匹配固定白名单或严格模板时保留，
     * 否则统一生成「业务异常[code=xxx] (requestId=...)」；所有未知/运行时/数据库异常仅保留异常类名与 requestId。</p>
     *
     * @param throwable 捕获到的异常
     * @param requestId 当前请求追踪 ID
     * @return 可安全落库的异常摘要
     */
    public static String summarizeThrowable(Throwable throwable, String requestId) {
        if (throwable == null) {
            return null;
        }
        String rid = normalizeRequestId(requestId);
        if (throwable instanceof BusinessException be) {
            return summarizeBusinessResult(be.getCode(), be.getMessage(), rid);
        }
        if (throwable instanceof MethodArgumentNotValidException
                || throwable instanceof BindException
                || throwable instanceof ConstraintViolationException) {
            return "参数校验失败 (requestId=" + rid + ")";
        }
        if (throwable instanceof HttpMessageNotReadableException
                || throwable instanceof MissingServletRequestParameterException
                || throwable instanceof MethodArgumentTypeMismatchException) {
            return "请求参数格式错误 (requestId=" + rid + ")";
        }
        if (throwable instanceof MaxUploadSizeExceededException) {
            return "上传文件超出大小限制 (requestId=" + rid + ")";
        }
        String className = throwable.getClass().getSimpleName();
        if (!StringUtils.hasText(className) || !className.matches("^[A-Za-z][A-Za-z0-9_$]{0,80}$")) {
            className = "Exception";
        }
        return "系统异常[" + className + "] (requestId=" + rid + ")";
    }

    /**
     * 写入侧：对业务异常或非 200 {@code Result} 生成安全摘要。
     * 若消息不满足严格完整匹配白名单或严格参数模板，统一降级为仅含业务码与 requestId 的固定摘要。
     *
     * @param code      业务状态码
     * @param message   原始提示文案
     * @param requestId 当前请求追踪 ID
     * @return 可安全落库的摘要
     */
    public static String summarizeBusinessResult(int code, String message, String requestId) {
        String rid = normalizeRequestId(requestId);
        if (isStrictlyAllowedMessage(message)) {
            return message.trim();
        }
        int safeCode = (code >= 100 && code <= 999) ? code : 500;
        return "业务异常[code=" + safeCode + "] (requestId=" + rid + ")";
    }

    /**
     * 输出侧过滤器（操作日志分页、管理总控台异常速览、日志 Excel 导出共用，同样保护历史存量行）。
     * 仅允许完整匹配的固定安全消息或严格限定参数格式的模板透出，其余一律返回脱敏占位符。
     *
     * @param rawErrorMsg 原始异常摘要（可为 null）
     * @param requestId   对应日志的 requestId
     * @return 经过敏感信息拦截与严格白名单校验后的摘要
     */
    public static String sanitizeForOutput(String rawErrorMsg, String requestId) {
        if (rawErrorMsg == null) {
            return null;
        }
        String trimmed = rawErrorMsg.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        String rid = normalizeRequestId(requestId);
        if (isStrictlyAllowedMessage(trimmed)) {
            return trimmed;
        }
        return redactedPlaceholder(rid);
    }

    /** 校验文本是否不含危险特征、长度受控，且完整命中固定白名单或严格参数模板。 */
    private static boolean isStrictlyAllowedMessage(String raw) {
        if (raw == null) {
            return false;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_SAFE_BUSINESS_LEN) {
            return false;
        }
        if (containsUnsafeContent(trimmed)) {
            return false;
        }
        if (EXACT_SAFE_MESSAGES.contains(trimmed)) {
            return true;
        }
        for (Pattern pattern : STRICT_SAFE_TEMPLATES) {
            if (pattern.matcher(trimmed).matches()) {
                return true;
            }
        }
        return false;
    }

    /** 检查是否包含换行、PII、密钥、SQL/堆栈或临床病历特征（纵深防御）。 */
    private static boolean containsUnsafeContent(String text) {
        if (text.indexOf('\n') >= 0 || text.indexOf('\r') >= 0) {
            return true;
        }
        if (SECRET_PATTERN.matcher(text).find()) {
            return true;
        }
        if (MOBILE_PATTERN.matcher(text).find()) {
            return true;
        }
        if (ID_CARD_PATTERN.matcher(text).find()) {
            return true;
        }
        if (LABELED_PII_PATTERN.matcher(text).find()) {
            return true;
        }
        if (TECHNICAL_DUMP_PATTERN.matcher(text).find()) {
            return true;
        }
        return CLINICAL_SNIPPET_PATTERN.matcher(text).find();
    }

    private static String redactedPlaceholder(String rid) {
        return "异常详情已脱敏 (requestId=" + rid + ")";
    }

    private static String normalizeRequestId(String requestId) {
        if (!StringUtils.hasText(requestId)) {
            return "-";
        }
        String trimmed = requestId.trim();
        return SAFE_REQUEST_ID_PATTERN.matcher(trimmed).matches() ? trimmed : "-";
    }
}
