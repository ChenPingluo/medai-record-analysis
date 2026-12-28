package com.medai.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.medai.common.constant.RoleEnum;
import com.medai.common.context.UserContext;
import com.medai.common.exception.BusinessException;
import com.medai.common.result.ErrorCode;
import com.medai.common.result.PageResult;
import com.medai.common.util.DesensitizeUtil;
import com.medai.dto.admin.vo.AdminConflictVO;
import com.medai.dto.auth.UserInfoVO;
import com.medai.dto.user.CreateUserReq;
import com.medai.dto.user.UpdateUserReq;
import com.medai.dto.user.UpdateUserStatusReq;
import com.medai.dto.user.UserQueryReq;
import com.medai.entity.SysUser;
import com.medai.mapper.MedicalRecordMapper;
import com.medai.mapper.PatientInfoMapper;
import com.medai.mapper.SysUserMapper;
import com.medai.service.UserService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 用户管理服务实现（成员 A）。
 *
 * <p>安全约束：所有返回均为脱敏后的 {@link UserInfoVO}；所有写操作开启事务；
 * 管理员不能禁用自己或将自身角色降级为 DOCTOR。</p>
 */
@Slf4j
@Service
public class UserServiceImpl implements UserService {

    private static final String DEFAULT_DEPARTMENT = "全科";
    private static final String DEFAULT_TITLE = "主治医师";
    private static final String INITIAL_PASSWORD = "123456";

    private final SysUserMapper sysUserMapper;
    private final PatientInfoMapper patientInfoMapper;
    private final MedicalRecordMapper medicalRecordMapper;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    /**
     * 构造用户管理服务实现（注入患者与病历 Mapper 用于角色变更前核对在用归属数据）。
     *
     * @param sysUserMapper       系统用户 Mapper
     * @param patientInfoMapper   患者档案 Mapper
     * @param medicalRecordMapper 病历主表 Mapper
     */
    @Autowired
    public UserServiceImpl(SysUserMapper sysUserMapper,
                           PatientInfoMapper patientInfoMapper,
                           MedicalRecordMapper medicalRecordMapper) {
        this.sysUserMapper = sysUserMapper;
        this.patientInfoMapper = patientInfoMapper;
        this.medicalRecordMapper = medicalRecordMapper;
    }

    /**
     * 分页查询用户：支持关键字（账号/姓名）、科室、状态组合筛选，按 ID 升序。
     */
    @Override
    public PageResult<UserInfoVO> pageUsers(UserQueryReq query) {
        long pageNum = query.getPageNum() == null || query.getPageNum() < 1 ? 1L : query.getPageNum();
        long pageSize = query.getPageSize() == null || query.getPageSize() < 1 || query.getPageSize() > 100
                ? 10L : query.getPageSize();

        LambdaQueryWrapper<SysUser> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(query.getKeyword())) {
            String kw = query.getKeyword().trim();
            wrapper.and(w -> w.like(SysUser::getUsername, kw).or().like(SysUser::getRealName, kw));
        }
        if (StringUtils.hasText(query.getDepartment())) {
            wrapper.like(SysUser::getDepartment, query.getDepartment().trim());
        }
        if (query.getStatus() != null) {
            wrapper.eq(SysUser::getStatus, query.getStatus());
        }
        wrapper.orderByAsc(SysUser::getId);

        Page<SysUser> page = sysUserMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        List<UserInfoVO> voList = page.getRecords().stream()
                .map(this::toUserInfoVO)
                .collect(Collectors.toList());
        return PageResult.of(voList, page.getTotal(), page.getCurrent(), page.getSize());
    }

    /**
     * 新增用户：用户名查重（冲突抛 409），密码 BCrypt 加密入库。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public UserInfoVO createUser(CreateUserReq req) {
        String username = req.getUsername().trim();
        Long count = sysUserMapper.selectCount(
                new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, username));
        if (count != null && count > 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "用户名已存在");
        }

        String role = StringUtils.hasText(req.getRole())
                ? req.getRole().trim() : RoleEnum.DOCTOR.name();
        if (!RoleEnum.ADMIN.name().equals(role) && !RoleEnum.DOCTOR.name().equals(role)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "角色只能为 ADMIN 或 DOCTOR");
        }

        SysUser user = new SysUser();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(req.getPassword()));
        user.setRealName(req.getRealName().trim());
        user.setDepartment(StringUtils.hasText(req.getDepartment())
                ? req.getDepartment().trim() : DEFAULT_DEPARTMENT);
        user.setTitle(StringUtils.hasText(req.getTitle())
                ? req.getTitle().trim() : DEFAULT_TITLE);
        user.setPhone(StringUtils.hasText(req.getPhone()) ? req.getPhone().trim() : null);
        user.setRole(role);
        user.setStatus(1);
        LocalDateTime now = LocalDateTime.now();
        user.setCreatedAt(now);
        user.setUpdatedAt(now);
        sysUserMapper.insert(user);
        log.info("管理员新增用户成功: operatorId={}, newUserId={}, username={}, role={}",
                UserContext.getUserId(), user.getId(), username, role);
        return toUserInfoVO(user);
    }

    /**
     * 修改用户资料：先加行锁再更新姓名、科室、职称、手机号（含 * 跳过）及可选角色；
     * 医生角色变更为管理员前必须核对名下无在用患者或病历，否则拦截引导先交接（F04）。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public UserInfoVO updateUser(Long id, UpdateUserReq req) {
        SysUser existing = requireExistingUserForUpdate(id);

        SysUser update = new SysUser();
        update.setId(existing.getId());
        update.setRealName(req.getRealName().trim());
        if (req.getDepartment() != null) {
            update.setDepartment(req.getDepartment().trim());
        }
        if (req.getTitle() != null) {
            update.setTitle(req.getTitle().trim());
        }
        // 脱敏手机号回显不覆盖原值
        if (req.getPhone() != null && !req.getPhone().contains("*")) {
            update.setPhone(req.getPhone().trim());
        }
        if (StringUtils.hasText(req.getRole())) {
            String role = req.getRole().trim();
            if (!RoleEnum.ADMIN.name().equals(role) && !RoleEnum.DOCTOR.name().equals(role)) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "角色只能为 ADMIN 或 DOCTOR");
            }
            // 防止当前登录管理员误操作把自己的角色降级导致失去管理权限
            if (id.equals(UserContext.getUserId()) && !RoleEnum.ADMIN.name().equals(role)) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "不能修改当前登录管理员自身的角色");
            }
            // F04：已持有 sys_user 排他锁，医生升为管理员前禁止遗留未交接的在用患者或病历
            if (RoleEnum.DOCTOR.name().equals(existing.getRole()) && RoleEnum.ADMIN.name().equals(role)) {
                long activePatients = patientInfoMapper.countActiveByCreatorId(id);
                long activeRecords = medicalRecordMapper.countActiveByDoctorId(id);
                if (activePatients > 0 || activeRecords > 0) {
                    throw new BusinessException(ErrorCode.CONFLICT,
                            String.format("该医生名下仍有 %d 名在用患者、%d 份在用病历，请先完成数据交接后再变更角色",
                                    activePatients, activeRecords),
                            AdminConflictVO.ofCount("HAS_ACTIVE_DATA", activePatients + activeRecords));
                }
            }
            update.setRole(role);
        }
        update.setUpdatedAt(LocalDateTime.now());
        sysUserMapper.updateById(update);
        log.info("管理员修改用户资料成功: operatorId={}, targetUserId={}", UserContext.getUserId(), id);
        return toUserInfoVO(sysUserMapper.selectById(id));
    }

    /**
     * 启用/禁用用户：先加行锁串行化并发写入，禁止禁用当前登录管理员自身。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateUserStatus(Long id, UpdateUserStatusReq req) {
        Integer status = req.getStatus();
        if (status == null || (status != 0 && status != 1)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "状态只能为0或1");
        }
        if (status == 0 && id != null && id.equals(UserContext.getUserId())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "不能禁用当前登录的管理员账号");
        }
        SysUser existing = requireExistingUserForUpdate(id);

        SysUser update = new SysUser();
        update.setId(existing.getId());
        update.setStatus(status);
        update.setUpdatedAt(LocalDateTime.now());
        sysUserMapper.updateById(update);
        log.info("管理员更新用户状态成功: operatorId={}, targetUserId={}, status={}",
                UserContext.getUserId(), id, status);
    }

    /**
     * 重置密码：将目标用户密码重置为初始密码 123456 的 BCrypt 哈希。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void resetPassword(Long id) {
        SysUser existing = requireExistingUser(id);
        SysUser update = new SysUser();
        update.setId(existing.getId());
        update.setPasswordHash(passwordEncoder.encode(INITIAL_PASSWORD));
        update.setUpdatedAt(LocalDateTime.now());
        sysUserMapper.updateById(update);
        log.info("管理员重置用户密码成功: operatorId={}, targetUserId={}", UserContext.getUserId(), id);
    }

    /** 根据 ID 加排他锁查询用户，不存在时抛 404 业务异常。 */
    private SysUser requireExistingUserForUpdate(Long id) {
        SysUser user = id == null ? null : sysUserMapper.selectByIdForUpdate(id);
        if (user == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "用户不存在");
        }
        return user;
    }

    /** 根据 ID 查询用户，不存在时抛 404 业务异常。 */
    private SysUser requireExistingUser(Long id) {
        SysUser user = id == null ? null : sysUserMapper.selectById(id);
        if (user == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "用户不存在");
        }
        return user;
    }

    /** SysUser 实体转 UserInfoVO（脱敏手机号，绝不返回 passwordHash）。 */
    private UserInfoVO toUserInfoVO(SysUser user) {
        UserInfoVO vo = new UserInfoVO();
        vo.setId(user.getId());
        vo.setUsername(user.getUsername());
        vo.setRealName(user.getRealName());
        vo.setDepartment(user.getDepartment());
        vo.setTitle(user.getTitle());
        vo.setPhone(DesensitizeUtil.maskPhone(user.getPhone()));
        vo.setRole(user.getRole());
        vo.setStatus(user.getStatus());
        vo.setCreatedAt(user.getCreatedAt());
        return vo;
    }
}
