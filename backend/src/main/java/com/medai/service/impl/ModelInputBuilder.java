package com.medai.service.impl;

import com.medai.entity.MedicalRecord;
import com.medai.entity.MedicalRecordVersion;
import com.medai.entity.PatientInfo;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 模型输入统一构造与隐私脱敏器（分析和多轮问答共用）。
 *
 * <p>核心边界：
 * 1. 结构化上下文彻底移除患者姓名字段，仅保留性别/年龄/临床病史与就诊信息；
 * 2. 对自由文本（过敏史、既往史、标题、病历原文、历史对话与当前提问）扫描并脱敏姓名、身份证号、手机号、邮箱与标注电话；
 * 3. 无敏感信息时病历临床原文保持逐字不变，不影响原文溯源偏移匹配。</p>
 */
public final class ModelInputBuilder {

    /** 问答注入模型上下文的最大病历原文字符数 */
    public static final int MAX_CHAT_RAW_CONTEXT_LEN = 12000;

    private static final Pattern LABELLED_NAME_PATTERN =
            Pattern.compile("(患者姓名|姓名)(\\s*[:：]\\s*)[\\u4e00-\\u9fa5·]{2,6}");
    private static final Pattern ID_CARD_18_PATTERN =
            Pattern.compile("(?<![0-9A-Za-z])[1-9]\\d{5}(?:19|20)\\d{2}(?:0[1-9]|1[0-2])(?:0[1-9]|[12]\\d|3[01])\\d{3}[\\dXx](?![0-9A-Za-z])");
    private static final Pattern ID_CARD_15_PATTERN =
            Pattern.compile("(?<![0-9A-Za-z])[1-9]\\d{5}\\d{2}(?:0[1-9]|1[0-2])(?:0[1-9]|[12]\\d|3[01])\\d{3}(?![0-9A-Za-z])");
    private static final Pattern MOBILE_PATTERN =
            Pattern.compile("(?<!\\d)1[3-9]\\d{9}(?!\\d)");
    private static final Pattern LABELLED_PHONE_PATTERN =
            Pattern.compile("((?:联系电话|电话|手机|联系方式|Tel|Phone)\\s*[:：]\\s*)[0-9\\-+()（）]{7,18}", Pattern.CASE_INSENSITIVE);
    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");

    private ModelInputBuilder() {
    }

    /**
     * 构造病历分析 User Message（供真实 DeepSeek 调用与发送前脱敏预览共同使用）。
     *
     * @param patient 患者档案（可为 null）
     * @param record  病历主表（可为 null）
     * @param version 病历版本（可为 null）
     * @return 脱敏后的消息文本与脱敏统计摘要
     */
    public static BuiltInput buildAnalysisUserMessage(PatientInfo patient,
                                                      MedicalRecord record,
                                                      MedicalRecordVersion version) {
        PatientInfo p = patient != null ? patient : new PatientInfo();
        MedicalRecord r = record != null ? record : new MedicalRecord();
        String patientName = p.getName();
        List<String> redactions = new ArrayList<>();
        int count = 0;

        if (StringUtils.hasText(patientName)) {
            redactions.add("已移除患者姓名字段");
            count += 1;
        }

        RedactionResult allergyRes = redactText(safeText(p.getAllergyHistory(), "未提及"), patientName);
        RedactionResult pastRes = redactText(safeText(p.getPastHistory(), "未提及"), patientName);
        RedactionResult titleRes = redactText(safeText(r.getTitle(), "未注明"), patientName);
        String raw = version != null && version.getRawContent() != null ? version.getRawContent() : "";
        RedactionResult rawRes = redactText(raw, patientName);

        count += allergyRes.redactedCount() + pastRes.redactedCount() + titleRes.redactedCount() + rawRes.redactedCount();
        appendUnique(redactions, allergyRes.redactions());
        appendUnique(redactions, pastRes.redactions());
        appendUnique(redactions, titleRes.redactions());
        appendUnique(redactions, rawRes.redactions());

        String text = "请分析以下临床病历，并严格按要求输出 JSON：\n\n"
                + "【患者基础档案】\n"
                + "- 患者标识：匿名病例（已去姓名）\n"
                + "- 性别：" + toChineseGender(p.getGender()) + "\n"
                + "- 年龄：" + (p.getAge() != null ? p.getAge() + "岁" : "未知") + "\n"
                + "- 档案过敏史：" + allergyRes.text() + "\n"
                + "- 档案既往史：" + pastRes.text() + "\n\n"
                + "【本次就诊信息】\n"
                + "- 就诊科室：" + safeText(r.getDepartment(), "未注明") + "\n"
                + "- 就诊类型：" + translateVisitType(r.getVisitType()) + "\n"
                + "- 就诊日期：" + (r.getVisitDate() != null ? r.getVisitDate().toString() : "未注明") + "\n"
                + "- 病历标题：" + titleRes.text() + "\n\n"
                + "【病历原文开始】\n" + rawRes.text() + "\n【病历原文结束】";

        return new BuiltInput(text, redactions, count);
    }

    /**
     * 构造多轮问答 System Message（与分析共用完全相同的脱敏规则与患者上下文边界）。
     *
     * @param patient 患者档案（可为 null）
     * @param record  病历主表（可为 null）
     * @param version 病历版本（可为 null）
     * @return 脱敏后的 System Message 与脱敏统计摘要
     */
    public static BuiltInput buildChatSystemMessage(PatientInfo patient,
                                                    MedicalRecord record,
                                                    MedicalRecordVersion version) {
        PatientInfo p = patient != null ? patient : new PatientInfo();
        MedicalRecord r = record != null ? record : new MedicalRecord();
        String patientName = p.getName();
        List<String> redactions = new ArrayList<>();
        int count = 0;

        if (StringUtils.hasText(patientName)) {
            redactions.add("已移除患者姓名字段");
            count += 1;
        }

        RedactionResult allergyRes = redactText(safeText(p.getAllergyHistory(), "未提及"), patientName);
        RedactionResult pastRes = redactText(safeText(p.getPastHistory(), "未提及"), patientName);
        RedactionResult titleRes = redactText(safeText(r.getTitle(), "未注明"), patientName);
        String raw = version != null && version.getRawContent() != null ? version.getRawContent() : "";
        if (raw.length() > MAX_CHAT_RAW_CONTEXT_LEN) {
            raw = raw.substring(0, MAX_CHAT_RAW_CONTEXT_LEN) + "\n……（原文过长已截断）";
        }
        RedactionResult rawRes = redactText(raw, patientName);

        count += allergyRes.redactedCount() + pastRes.redactedCount() + titleRes.redactedCount() + rawRes.redactedCount();
        appendUnique(redactions, allergyRes.redactions());
        appendUnique(redactions, pastRes.redactions());
        appendUnique(redactions, titleRes.redactions());
        appendUnique(redactions, rawRes.redactions());

        String text = "你是严谨的临床病历智能助手，请基于以下脱敏后的指定病历与患者档案回答医生的追问。要求：\n"
                + "1) 回答结合具体病历原文、指标和过敏史，专业简洁有条理；\n"
                + "2) 严禁编造病历未提及的事实；\n"
                + "3) 不提供确定性处方剂量，结尾提醒以执业医师判断为准；\n"
                + "4) 默认用 Markdown 列表分段清晰回答。\n\n"
                + "【患者档案】\n"
                + "患者标识：匿名病例（已去姓名），性别：" + toChineseGender(p.getGender()) + "，年龄："
                + (p.getAge() != null ? p.getAge() + "岁" : "未知") + "\n"
                + "过敏史：" + allergyRes.text() + "\n"
                + "既往史：" + pastRes.text() + "\n\n"
                + "【本次病历】\n"
                + "标题：" + titleRes.text() + "，科室：" + safeText(r.getDepartment(), "未注明")
                + "，就诊类型：" + translateVisitType(r.getVisitType()) + "，就诊日期："
                + (r.getVisitDate() != null ? r.getVisitDate().toString() : "未注明")
                + "，当前对话基于版本 v" + (version != null && version.getVersionNo() != null ? version.getVersionNo() : "?") + "\n\n"
                + "【病历原文】\n" + rawRes.text();

        return new BuiltInput(text, redactions, count);
    }

    /**
     * 对自由文本执行轻量隐私检测与脱敏替换。
     *
     * @param text        待检查文本
     * @param patientName 患者真实姓名（可为 null；长度 ≥ 2 时做精确替换）
     * @return 脱敏结果
     */
    public static RedactionResult redactText(String text, String patientName) {
        if (text == null || text.isEmpty()) {
            return new RedactionResult("", List.of(), 0);
        }
        String current = text;
        List<String> notes = new ArrayList<>();
        int total = 0;

        // 1. 替换档案中已知患者姓名（长度 ≥ 2 避免单字误伤临床文本）
        if (patientName != null) {
            String trimmedName = patientName.trim();
            if (trimmedName.length() >= 2 && current.contains(trimmedName)) {
                int hit = countOccurrences(current, trimmedName);
                current = current.replace(trimmedName, "[姓名已脱敏]");
                total += hit;
                notes.add("自由文本脱敏姓名 " + hit + " 处");
            }
        }

        // 2. 替换显式标注的“姓名：xxx”
        ReplaceOutcome labelledName = replaceAll(current, LABELLED_NAME_PATTERN, "$1$2[姓名已脱敏]");
        if (labelledName.count > 0) {
            current = labelledName.text;
            total += labelledName.count;
            notes.add("自由文本脱敏标注姓名 " + labelledName.count + " 处");
        }

        // 3. 替换 18 位 / 15 位身份证号
        ReplaceOutcome id18 = replaceAll(current, ID_CARD_18_PATTERN, "[身份证号已脱敏]");
        ReplaceOutcome id15 = replaceAll(id18.text, ID_CARD_15_PATTERN, "[身份证号已脱敏]");
        int idCount = id18.count + id15.count;
        if (idCount > 0) {
            current = id15.text;
            total += idCount;
            notes.add("自由文本脱敏身份证号 " + idCount + " 处");
        }

        // 4. 替换手机号与显式标注电话
        ReplaceOutcome mobile = replaceAll(current, MOBILE_PATTERN, "[手机号已脱敏]");
        ReplaceOutcome labelledPhone = replaceAll(mobile.text, LABELLED_PHONE_PATTERN, "$1[电话已脱敏]");
        int phoneCount = mobile.count + labelledPhone.count;
        if (phoneCount > 0) {
            current = labelledPhone.text;
            total += phoneCount;
            notes.add("自由文本脱敏电话/手机 " + phoneCount + " 处");
        }

        // 5. 替换电子邮箱
        ReplaceOutcome email = replaceAll(current, EMAIL_PATTERN, "[邮箱已脱敏]");
        if (email.count > 0) {
            current = email.text;
            total += email.count;
            notes.add("自由文本脱敏邮箱 " + email.count + " 处");
        }

        return new RedactionResult(current, notes, total);
    }

    /** 性别枚举转中文。 */
    public static String toChineseGender(String gender) {
        if (gender == null) {
            return "未知";
        }
        return switch (gender.trim().toUpperCase(Locale.ROOT)) {
            case "MALE" -> "男";
            case "FEMALE" -> "女";
            default -> gender;
        };
    }

    /** 就诊类型枚举转中文。 */
    public static String translateVisitType(String visitType) {
        if (visitType == null) {
            return "未注明";
        }
        return switch (visitType) {
            case "OUTPATIENT" -> "门诊";
            case "INPATIENT" -> "住院";
            case "EMERGENCY" -> "急诊";
            default -> visitType;
        };
    }

    private static ReplaceOutcome replaceAll(String input, Pattern pattern, String replacement) {
        Matcher matcher = pattern.matcher(input);
        StringBuilder sb = new StringBuilder();
        int count = 0;
        while (matcher.find()) {
            matcher.appendReplacement(sb, replacement);
            count++;
        }
        if (count == 0) {
            return new ReplaceOutcome(input, 0);
        }
        matcher.appendTail(sb);
        return new ReplaceOutcome(sb.toString(), count);
    }

    private static int countOccurrences(String text, String target) {
        int count = 0;
        int idx = 0;
        while ((idx = text.indexOf(target, idx)) >= 0) {
            count++;
            idx += target.length();
        }
        return count;
    }

    private static void appendUnique(List<String> dest, List<String> src) {
        for (String s : src) {
            if (!dest.contains(s)) {
                dest.add(s);
            }
        }
    }

    private static String safeText(String text, String fallback) {
        return StringUtils.hasText(text) ? text : fallback;
    }

    private record ReplaceOutcome(String text, int count) {
    }

    /** 单段文本脱敏结果。 */
    public record RedactionResult(String text, List<String> redactions, int redactedCount) {
    }

    /** 构造完成后的模型输入文本与脱敏摘要。 */
    public record BuiltInput(String text, List<String> redactions, int redactedCount) {
    }
}
