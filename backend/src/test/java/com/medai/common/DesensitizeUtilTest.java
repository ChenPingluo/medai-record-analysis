package com.medai.common;

import com.medai.common.util.DesensitizeUtil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * UT-01：医疗隐私脱敏工具单元测试（纯 JUnit 5，不启动 Spring、不依赖数据库）。
 *
 * <p>覆盖：手机号脱敏、18 位身份证脱敏、空值安全、防二次脱敏、过短字符串边界处理。</p>
 */
class DesensitizeUtilTest {

    /** 标准 11 位手机号保留前 3 后 4，中间 4 位替换为 ****。 */
    @Test
    @DisplayName("UT-01-1 标准手机号脱敏为 138****8899")
    void testMaskPhoneStandard() {
        assertEquals("138****8899", DesensitizeUtil.maskPhone("13852718899"));
        assertEquals("138****8899", DesensitizeUtil.desensitizePhone("13852718899"));
        assertEquals("138****5678", DesensitizeUtil.maskPhone("13812345678"));
    }

    /** 18 位身份证保留前 4 后 4，中间 10 位星号，总长度仍为 18。 */
    @Test
    @DisplayName("UT-01-2 18 位身份证脱敏为 3210**********1234")
    void testMaskIdCardStandard() {
        String masked = DesensitizeUtil.maskIdCard("321002196405121234");
        assertEquals("3210**********1234", masked);
        assertEquals(18, masked.length());
        assertEquals("3210**********1234", DesensitizeUtil.desensitizeIdCard("321002196405121234"));
    }

    /** null、空字符串与纯空白字符串均不抛 NullPointerException。 */
    @Test
    @DisplayName("UT-01-3 null、空串与空白字符串安全处理不抛 NPE")
    void testNullAndBlankSafe() {
        assertDoesNotThrow(() -> {
            assertNull(DesensitizeUtil.maskPhone(null));
            assertNull(DesensitizeUtil.desensitizePhone(null));
            assertNull(DesensitizeUtil.maskIdCard(null));
            assertNull(DesensitizeUtil.desensitizeIdCard(null));

            assertEquals("", DesensitizeUtil.maskPhone(""));
            assertEquals("", DesensitizeUtil.maskIdCard(""));
            assertEquals("   ", DesensitizeUtil.maskPhone("   "));
            assertEquals("   ", DesensitizeUtil.maskIdCard("   "));
        });
    }

    /** 已包含 * 的已脱敏字符串原样返回，避免二次脱敏破坏展示。 */
    @Test
    @DisplayName("UT-01-4 已脱敏字符串原样返回不二次脱敏")
    void testAlreadyMaskedNotChanged() {
        assertEquals("138****8899", DesensitizeUtil.maskPhone("138****8899"));
        assertEquals("3210**********1234", DesensitizeUtil.maskIdCard("3210**********1234"));
        assertEquals("138****5678", DesensitizeUtil.desensitizePhone("138****5678"));
    }

    /** 过短字符串（1~6 位）不抛字符串越界异常，且长度保持可控。 */
    @Test
    @DisplayName("UT-01-5 过短手机号与身份证字符串安全脱敏不越界")
    void testShortStringsSafe() {
        String[] shortInputs = {"1", "12", "123", "1234", "12345", "123456"};
        for (String input : shortInputs) {
            String maskedPhone = assertDoesNotThrow(() -> DesensitizeUtil.maskPhone(input));
            String maskedIdCard = assertDoesNotThrow(() -> DesensitizeUtil.maskIdCard(input));
            assertTrue(maskedPhone.contains("*"), "短手机号脱敏结果应包含星号: " + maskedPhone);
            assertFalse(maskedPhone.equals(input), "短手机号不应原样泄露: " + maskedPhone);
            assertTrue(maskedIdCard.contains("*"), "短身份证脱敏结果应包含星号: " + maskedIdCard);
            assertEquals(input.length(), maskedIdCard.length(), "身份证脱敏不应改变长度");
        }
    }
}
