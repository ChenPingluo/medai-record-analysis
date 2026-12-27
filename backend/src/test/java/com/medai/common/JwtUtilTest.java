package com.medai.common;

import com.medai.common.context.LoginUser;
import com.medai.common.util.JwtUtil;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * UT-02：JWT 签发与解析工具单元测试（纯 JUnit 5，不启动 Spring 上下文）。
 *
 * <p>覆盖：正常签发与字段还原、签名段篡改拦截、过期 Token 拦截、错误密钥拦截。</p>
 */
class JwtUtilTest {

    /** 测试签名密钥（长度大于 32 字节满足 HMAC-SHA 最小密钥长度要求） */
    private static final String SECRET = "{{SECRET_trqflzbl}}123456789abcdef0";

    /** 41 字节错误密钥（同属 HmacSHA256 有效密钥长度区间 32~47 字节，确保走纯签名校验失败分支） */
    private static final String WRONG_SECRET = "wrong-secret-key-for-unit-test-1234567890";

    /** 正常签发的 Token 可通过 parseToken / parseLoginUser 完整还原五个核心字段。 */
    @Test
    @DisplayName("UT-02-1 有效 Token 正确还原 userId/username/role/realName/department")
    void testGenerateAndParseToken() {
        JwtUtil jwtUtil = new JwtUtil(SECRET, 3600L);
        String token = jwtUtil.generateToken(2L, "dr_zhang", "DOCTOR", "张明远", "心血管内科");

        assertNotNull(token);
        Claims claims = jwtUtil.parseToken(token);
        assertEquals("2", claims.getSubject());
        assertEquals("dr_zhang", claims.get("username", String.class));
        assertEquals("DOCTOR", claims.get("role", String.class));
        assertEquals("张明远", claims.get("realName", String.class));
        assertEquals("心血管内科", claims.get("department", String.class));

        LoginUser loginUser = jwtUtil.parseLoginUser(token);
        assertEquals(2L, loginUser.getUserId());
        assertEquals("dr_zhang", loginUser.getUsername());
        assertEquals("DOCTOR", loginUser.getRole());
        assertEquals("张明远", loginUser.getRealName());
        assertEquals("心血管内科", loginUser.getDepartment());

        // 同时验证支持携带 Bearer 前缀解析
        LoginUser fromBearer = jwtUtil.parseLoginUser("Bearer " + token);
        assertEquals(2L, fromBearer.getUserId());
    }

    /** 篡改签名段中间字符后，HMAC 签名校验失败抛出 JwtException。 */
    @Test
    @DisplayName("UT-02-2 篡改 Token 签名段字符抛出 JwtException")
    void testTamperedTokenRejected() {
        JwtUtil jwtUtil = new JwtUtil(SECRET, 3600L);
        String token = jwtUtil.generateToken(2L, "dr_zhang", "DOCTOR", "张明远", "心血管内科");

        // 签名段位于最后一段，修改倒数第 10 位（非 base64 填充位）必定改变签名字节
        int index = token.length() - 10;
        char original = token.charAt(index);
        char replaced = original == 'A' ? 'B' : 'A';
        String tampered = token.substring(0, index) + replaced + token.substring(index + 1);

        assertThrows(JwtException.class, () -> jwtUtil.parseToken(tampered));
        assertThrows(JwtException.class, () -> jwtUtil.parseLoginUser(tampered));
    }

    /** 使用负有效期签发的过期 Token，解析时抛出 ExpiredJwtException（JwtException 子类）。 */
    @Test
    @DisplayName("UT-02-3 过期 Token 解析抛出 JwtException")
    void testExpiredTokenRejected() {
        JwtUtil expiredIssuer = new JwtUtil(SECRET, -3600L);
        String expiredToken = expiredIssuer.generateToken(1L, "admin", "ADMIN", "系统管理员", "信息科");

        JwtUtil normalVerifier = new JwtUtil(SECRET, 3600L);
        assertThrows(JwtException.class, () -> normalVerifier.parseToken(expiredToken));
        assertThrows(JwtException.class, () -> normalVerifier.parseLoginUser(expiredToken));
    }

    /** 使用不同密钥签发的 Token 无法通过本实例验签。 */
    @Test
    @DisplayName("UT-02-4 使用错误密钥解析他人 Token 抛出 JwtException")
    void testWrongSecretRejected() {
        JwtUtil issuer = new JwtUtil(SECRET, 3600L);
        JwtUtil wrongKeyVerifier = new JwtUtil(WRONG_SECRET, 3600L);
        String token = issuer.generateToken(1L, "admin", "ADMIN", "系统管理员", "信息科");

        assertThrows(JwtException.class, () -> wrongKeyVerifier.parseToken(token));
        assertThrows(JwtException.class, () -> wrongKeyVerifier.parseLoginUser(token));
    }
}
