package com.medai.common.util;

/**
 * 医疗隐私脱敏工具类（纯静态方法）。
 *
 * <p>列表与详情接口默认对手机号、身份证号调用本工具脱敏；已脱敏字符串原样返回，避免二次脱敏。</p>
 */
public final class DesensitizeUtil {

    private DesensitizeUtil() {
    }

    /**
     * 手机号脱敏：标准 11 位手机号保留前 3 位与后 4 位，中间 4 位以 **** 代替。
     *
     * @param phone 原始手机号
     * @return 脱敏后的手机号；null/空白/已含 * 的输入原样返回
     */
    public static String maskPhone(String phone) {
        if (phone == null || phone.isBlank() || phone.contains("*")) {
            return phone;
        }
        int len = phone.length();
        if (len >= 11) {
            return phone.substring(0, 3) + "****" + phone.substring(len - 4);
        }
        // 非标准短号：尽量保留首尾并避免重叠
        if (len >= 7) {
            return phone.substring(0, 3) + "***" + phone.substring(len - 2);
        }
        if (len >= 4) {
            return phone.substring(0, 2) + "*" + phone.substring(len - 1);
        }
        return phone.substring(0, len - 1) + "*";
    }

    /**
     * {@link #maskPhone(String)} 的语义别名，供 VO 转换代码按习惯调用。
     */
    public static String desensitizePhone(String phone) {
        return maskPhone(phone);
    }

    /**
     * 身份证号脱敏：18 位身份证保留前 4 位与后 4 位，中间 10 位以星号填充（总长仍为 18）。
     *
     * @param idCard 原始身份证号
     * @return 脱敏后的身份证号；null/空白/已含 * 的输入原样返回
     */
    public static String maskIdCard(String idCard) {
        if (idCard == null || idCard.isBlank() || idCard.contains("*")) {
            return idCard;
        }
        int len = idCard.length();
        // 所有分支保持与输入等长，中间用 * 填充，避免短串越界或拼接后长度膨胀
        if (len >= 12) {
            return idCard.substring(0, 4) + repeatStar(len - 8) + idCard.substring(len - 4);
        }
        if (len >= 7) {
            return idCard.substring(0, 2) + repeatStar(len - 4) + idCard.substring(len - 2);
        }
        if (len >= 3) {
            return idCard.charAt(0) + repeatStar(len - 2) + idCard.charAt(len - 1);
        }
        if (len == 2) {
            return idCard.charAt(0) + "*";
        }
        return "*";
    }

    /**
     * {@link #maskIdCard(String)} 的语义别名，供 VO 转换代码按习惯调用。
     */
    public static String desensitizeIdCard(String idCard) {
        return maskIdCard(idCard);
    }

    /** 生成指定个数的星号字符串。 */
    private static String repeatStar(int count) {
        return "*".repeat(Math.max(0, count));
    }
}
