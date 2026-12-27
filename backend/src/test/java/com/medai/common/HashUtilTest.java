package com.medai.common;

import com.medai.common.util.HashUtil;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * SHA-256 哈希工具单元测试（UT-04，验证病历版本去重依据）。
 *
 * <p>纯 JUnit 5 测试，不加载 Spring 容器与数据库。</p>
 */
class HashUtilTest {

    /** 标准 SHA-256 十六进制格式：64 位小写 0-9a-f */
    private static final String SHA256_HEX_REGEX = "^[0-9a-f]{64}$";

    /**
     * 相同原文两次计算哈希完全一致，且为 64 位小写 hex（附带标准向量校验）。
     */
    @Test
    void sameRawContentProducesIdenticalLowerHexHash() {
        String raw = "主诉：反复胸闷3天。\n现病史：患者活动后胸闷加重。";

        String first = HashUtil.sha256(raw);
        String second = HashUtil.sha256(raw);

        assertEquals(first, second, "相同原文的 SHA-256 必须一致");
        assertEquals(64, first.length(), "SHA-256 hex 长度必须为 64");
        assertTrue(first.matches(SHA256_HEX_REGEX), "哈希必须为 64 位小写十六进制");
        // 标准测试向量 "abc" 的 SHA-256 固定值
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", HashUtil.sha256("abc"));
    }

    /**
     * 修改原文 1 个字或在末尾加一个句号后，哈希必须发生变化（防止误复用旧版本）。
     */
    @Test
    void modifyingOneCharacterChangesHash() {
        String original = "初步诊断：急性支气管炎。";
        String changedWord = "初步诊断：急性支气管哮喘。";
        String appendedPeriod = original + "。";

        String baseHash = HashUtil.sha256(original);

        assertNotEquals(baseHash, HashUtil.sha256(changedWord), "修改一个字后哈希必须变化");
        assertNotEquals(baseHash, HashUtil.sha256(appendedPeriod), "末尾追加句号后哈希必须变化");
        assertNotEquals(HashUtil.sha256(changedWord), HashUtil.sha256(appendedPeriod));
        assertTrue(HashUtil.sha256(changedWord).matches(SHA256_HEX_REGEX));
    }

    /**
     * 空串、null 与中文超长文本哈希稳定且不抛异常。
     */
    @Test
    void emptyNullAndLongChineseTextHashStable() {
        String emptyHash = HashUtil.sha256("");
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", emptyHash, "空串 SHA-256 标准值");
        assertEquals(emptyHash, HashUtil.sha256(null), "null 应按空串处理");
        assertFalse(emptyHash.isBlank());

        String longChinese = "主诉：反复胸痛伴心悸，既往高血压病史10年。".repeat(20000);
        String hashA = assertDoesNotThrow(() -> HashUtil.sha256(longChinese));
        String hashB = assertDoesNotThrow(() -> HashUtil.sha256(longChinese));
        assertEquals(hashA, hashB, "超长中文文本哈希必须稳定可复现");
        assertTrue(hashA.matches(SHA256_HEX_REGEX));
    }
}
