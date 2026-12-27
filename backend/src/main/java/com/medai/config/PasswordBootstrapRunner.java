package com.medai.config;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.medai.entity.SysUser;
import com.medai.mapper.SysUserMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 初始密码自举升级器：应用启动后自动将 init_data.sql 中 PLAIN: 前缀密码转为 BCrypt 密文。
 *
 * <p>对数据库异常（如表尚未创建）做了 try-catch 保护，不会导致应用启动失败。</p>
 */
@Slf4j
@Component
public class PasswordBootstrapRunner implements ApplicationRunner {

    /** 初始明文密码前缀标记 */
    private static final String PLAIN_PREFIX = "PLAIN:";

    private final SysUserMapper sysUserMapper;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    /**
     * 构造密码升级器。
     *
     * @param sysUserMapper 系统用户 Mapper
     */
    public PasswordBootstrapRunner(SysUserMapper sysUserMapper) {
        this.sysUserMapper = sysUserMapper;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            List<SysUser> users = sysUserMapper.selectList(
                    new LambdaQueryWrapper<SysUser>()
                            .likeRight(SysUser::getPasswordHash, PLAIN_PREFIX)
            );
            int upgraded = 0;
            for (SysUser user : users) {
                String hash = user.getPasswordHash();
                if (hash != null && hash.startsWith(PLAIN_PREFIX)) {
                    String rawPassword = hash.substring(PLAIN_PREFIX.length());
                    SysUser update = new SysUser();
                    update.setId(user.getId());
                    update.setPasswordHash(passwordEncoder.encode(rawPassword));
                    sysUserMapper.updateById(update);
                    upgraded++;
                }
            }
            if (upgraded > 0) {
                log.info("PasswordBootstrapRunner：已将 {} 个 PLAIN: 前缀初始密码升级为 BCrypt 密文", upgraded);
            } else {
                log.info("PasswordBootstrapRunner：无需升级的用户密码");
            }
        } catch (Exception e) {
            log.warn("PasswordBootstrapRunner 跳过执行（可能数据库表尚未初始化或连接异常）: {}", e.getMessage());
        }
    }
}
