package com.medai.common.util;

import com.medai.dto.analysis.AiAnalysisPayload;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 原文引用三级定位工具（EXACT → FUZZY → UNMATCHED），防止大模型幻觉偏移量。
 *
 * <p>算法严格对齐 docs/07 §3：
 * 第一级直接 indexOf 精确匹配；第二级跳过空白与中英文标点、全角转半角、英文转小写后容错匹配，
 * 再通过 origIndexMap 反查回原文精确字符区间；两级均未命中则安全返回 (-1, -1, UNMATCHED)。</p>
 */
public class TextMatchUtil {

    /** 精确子串命中 */
    public static final String EXACT = "EXACT";
    /** 归一化容错命中 */
    public static final String FUZZY = "FUZZY";
    /** 未定位到原文 */
    public static final String UNMATCHED = "UNMATCHED";

    /** 中文特有标点集合（英文/全角转换后的 ASCII 标点另行判断） */
    private static final String CHINESE_PUNCTUATION = "，。、；：？！（）【】《》「」『』“”‘’—…～·、￥";

    /**
     * 在病历原文中定位证据摘录的三级匹配入口。
     *
     * @param rawContent    病历原文
     * @param evidenceQuote 模型摘录的证据片段
     * @return 匹配结果（含 startOffset, endOffset, matchStatus），区间统一为左闭右开 [start, end)
     */
    public static MatchResult match(String rawContent, String evidenceQuote) {
        // 1. 空白或长度不足 2 字直接拦截，避免无意义单字/标点高亮
        if (rawContent == null || rawContent.isEmpty() || evidenceQuote == null) {
            return unmatched();
        }
        String trimmedQuote = evidenceQuote.trim();
        if (trimmedQuote.length() < 2) {
            return unmatched();
        }

        // 2. 第一级：精确子串匹配
        int exactIdx = rawContent.indexOf(trimmedQuote);
        if (exactIdx >= 0) {
            return new MatchResult(exactIdx, exactIdx + trimmedQuote.length(), EXACT);
        }

        // 3. 第二级：归一化容错匹配
        NormalizedText normalizedRaw = normalizeWithMapping(rawContent);
        String normalizedQuote = normalizeText(trimmedQuote);
        if (normalizedRaw.text.length() == 0 || normalizedQuote.isEmpty()) {
            return unmatched();
        }
        int normStart = normalizedRaw.text.indexOf(normalizedQuote);
        if (normStart < 0) {
            return unmatched();
        }
        int normEnd = normStart + normalizedQuote.length();
        int origStart = normalizedRaw.origIndexMap.get(normStart);
        int origEnd = normalizedRaw.origIndexMap.get(normEnd - 1) + 1;

        // 4. 通过原始下标映射还原真实区间 [startOffset, endOffset)
        return new MatchResult(origStart, origEnd, FUZZY);
    }

    /**
     * 遍历填充 AiAnalysisPayload 内全部带溯源字段的偏移量与匹配状态（null 安全）。
     *
     * @param rawContent 病历原文
     * @param payload    DeepSeek 解析后的结构化载荷（允许部分字段或内部列表为 null）
     */
    public static void fillEvidence(String rawContent, AiAnalysisPayload payload) {
        if (payload == null) {
            return;
        }
        AiAnalysisPayload.StructuredInfo structured = payload.getStructured();
        if (structured != null) {
            fillEvidenceField(rawContent, structured.getChiefComplaint());
            fillEvidenceField(rawContent, structured.getAllergyHistory());
            if (structured.getSymptoms() != null) {
                for (AiAnalysisPayload.EvidenceField item : structured.getSymptoms()) {
                    fillEvidenceField(rawContent, item);
                }
            }
            if (structured.getPastHistory() != null) {
                for (AiAnalysisPayload.EvidenceField item : structured.getPastHistory()) {
                    fillEvidenceField(rawContent, item);
                }
            }
            if (structured.getAbnormalIndicators() != null) {
                for (AiAnalysisPayload.AbnormalIndicator item : structured.getAbnormalIndicators()) {
                    if (item != null) {
                        applyResult(item::setStartOffset, item::setEndOffset, item::setMatchStatus,
                                match(rawContent, item.getEvidenceQuote()));
                    }
                }
            }
        }
        if (payload.getDiagnoses() != null) {
            for (AiAnalysisPayload.DiagnosisItem item : payload.getDiagnoses()) {
                if (item != null) {
                    applyResult(item::setStartOffset, item::setEndOffset, item::setMatchStatus,
                            match(rawContent, item.getEvidenceQuote()));
                }
            }
        }
        if (payload.getAiQcIssues() != null) {
            for (AiAnalysisPayload.AiQcItem item : payload.getAiQcIssues()) {
                if (item != null) {
                    applyResult(item::setStartOffset, item::setEndOffset, item::setMatchStatus,
                            match(rawContent, item.getEvidenceQuote()));
                }
            }
        }
    }

    /** 填充单个 EvidenceField（null 安全）。 */
    private static void fillEvidenceField(String rawContent, AiAnalysisPayload.EvidenceField field) {
        if (field != null) {
            applyResult(field::setStartOffset, field::setEndOffset, field::setMatchStatus,
                    match(rawContent, field.getEvidenceQuote()));
        }
    }

    /** 将匹配结果统一写入目标字段。 */
    private static void applyResult(java.util.function.Consumer<Integer> startSetter,
                                    java.util.function.Consumer<Integer> endSetter,
                                    java.util.function.Consumer<String> statusSetter,
                                    MatchResult result) {
        startSetter.accept(result.getStartOffset());
        endSetter.accept(result.getEndOffset());
        statusSetter.accept(result.getMatchStatus());
    }

    /** 构造未命中结果 (-1, -1, UNMATCHED)。 */
    private static MatchResult unmatched() {
        return new MatchResult(-1, -1, UNMATCHED);
    }

    /** 仅生成归一化字符串（用于 evidenceQuote）。 */
    private static String normalizeText(String source) {
        return normalizeWithMapping(source).text;
    }

    /**
     * 归一化文本并同步维护归一化字符下标到原始字符下标的映射数组。
     * 规则：跳过空白符与中英文标点；全角可打印字符（FF01~FF5E）转半角（c - 65248）；英文转小写。
     */
    private static NormalizedText normalizeWithMapping(String source) {
        StringBuilder builder = new StringBuilder(source.length());
        List<Integer> indexMap = new ArrayList<>(source.length());
        for (int i = 0; i < source.length(); i++) {
            char c = source.charAt(i);
            if (c == '\u3000' || c == '\u00A0' || Character.isWhitespace(c)) {
                continue;
            }
            // 全角 ASCII 转半角（如 ，→, （→( ）
            if (c >= 0xFF01 && c <= 0xFF5E) {
                c = (char) (c - 65248);
            }
            if (isPunctuation(c)) {
                continue;
            }
            builder.append(Character.toLowerCase(c));
            indexMap.add(i);
        }
        return new NormalizedText(builder.toString(), indexMap);
    }

    /** 判断字符是否为需要忽略的中英文标点。 */
    private static boolean isPunctuation(char c) {
        if (c < 128) {
            return !Character.isLetterOrDigit(c);
        }
        return CHINESE_PUNCTUATION.indexOf(c) >= 0
                || Character.getType(c) == Character.OTHER_PUNCTUATION
                || Character.getType(c) == Character.START_PUNCTUATION
                || Character.getType(c) == Character.END_PUNCTUATION
                || Character.getType(c) == Character.INITIAL_QUOTE_PUNCTUATION
                || Character.getType(c) == Character.FINAL_QUOTE_PUNCTUATION
                || Character.getType(c) == Character.DASH_PUNCTUATION;
    }

    /** 归一化文本与原始下标映射的内部载体。 */
    private static class NormalizedText {
        private final String text;
        private final List<Integer> origIndexMap;

        private NormalizedText(String text, List<Integer> origIndexMap) {
            this.text = text;
            this.origIndexMap = origIndexMap;
        }
    }

    /**
     * 原文匹配结果值对象。
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MatchResult {
        /** 原文起始下标（含），未命中为 -1 */
        private Integer startOffset;
        /** 原文结束下标（不含），未命中为 -1 */
        private Integer endOffset;
        /** 匹配状态：EXACT / FUZZY / UNMATCHED */
        private String matchStatus;
    }
}
