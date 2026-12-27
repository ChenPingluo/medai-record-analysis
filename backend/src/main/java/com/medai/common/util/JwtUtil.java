package com.medai.common.util;

import com.medai.common.context.LoginUser;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

/**
 * JWT 签发与解析工具类（基于 jjwt 0.12.5）。
 *
 * <p>Payload 中 subject 存用户 ID，附加 username / realName / department / role 四个 Claim。</p>
 */
@Component
public class JwtUtil {

    private final SecretKey key;
    private final long expirationSeconds;

    /**
     * 构造 JWT 工具实例（Spring 通过 @Value 注入配置；纯单测可直接 new JwtUtil(secret, 3600L)）。
     *
     * @param secret            HMAC 签名密钥（建议不少于 32 字节）
     * @param expirationSeconds 令牌有效期（秒）
     */
    public JwtUtil(@Value("${jwt.secret}") String secret,
                   @Value("${jwt.expiration-seconds}") long expirationSeconds) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationSeconds = expirationSeconds;
    }

    /**
     * 根据登录用户对象签发 JWT。
     *
     * @param user 登录用户对象
     * @return JWT 字符串
     */
    public String generateToken(LoginUser user) {
        return generateToken(user.getUserId(), user.getUsername(), user.getRole(),
                user.getRealName(), user.getDepartment());
    }

    /**
     * 根据用户核心字段签发 JWT。
     *
     * @param userId      用户 ID
     * @param username    登录账号
     * @param role        角色编码
     * @param realName    真实姓名
     * @param department  所属科室
     * @return JWT 字符串
     */
    public String generateToken(Long userId, String username, String role, String realName, String department) {
        Date now = new Date();
        Date expiration = new Date(now.getTime() + expirationSeconds * 1000L);
        return Jwts.builder()
                .subject(String.valueOf(userId))
                .claim("username", username)
                .claim("realName", realName)
                .claim("department", department)
                .claim("role", role)
                .issuedAt(now)
                .expiration(expiration)
                .signWith(key)
                .compact();
    }

    /**
     * 解析并校验 JWT（自动验签与过期检查）。
     *
     * @param token JWT 字符串（兼容带 Bearer 前缀）
     * @return 解析后的 Claims
     * @throws JwtException 签名错误、格式非法或令牌过期时抛出
     */
    public Claims parseToken(String token) throws JwtException {
        String pureToken = stripBearerPrefix(token);
        return Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(pureToken)
                .getPayload();
    }

    /**
     * 解析 JWT 并还原为 {@link LoginUser} 对象。
     *
     * @param token JWT 字符串
     * @return 登录用户对象
     * @throws JwtException 令牌无效或过期时抛出
     */
    public LoginUser parseLoginUser(String token) throws JwtException {
        Claims claims = parseToken(token);
        Long userId = Long.valueOf(claims.getSubject());
        return new LoginUser(
                userId,
                claims.get("username", String.class),
                claims.get("realName", String.class),
                claims.get("department", String.class),
                claims.get("role", String.class)
        );
    }

    /** 去除可选的 Bearer 前缀并去空格。 */
    private String stripBearerPrefix(String token) {
        if (token != null && token.startsWith("Bearer ")) {
            return token.substring(7).trim();
        }
        return token == null ? "" : token.trim();
    }
}
