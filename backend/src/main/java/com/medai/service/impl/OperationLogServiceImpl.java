package com.medai.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.medai.common.result.PageResult;
import com.medai.common.util.LogErrorSanitizer;
import com.medai.dto.log.OperationLogQueryReq;
import com.medai.dto.log.OperationLogVO;
import com.medai.entity.SysOperationLog;
import com.medai.mapper.SysOperationLogMapper;
import com.medai.service.OperationLogService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 操作与异常日志查询服务实现（成员 A）。
 */
@Slf4j
@Service
public class OperationLogServiceImpl implements OperationLogService {

    private static final Pattern DATE_ONLY_PATTERN = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");
    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final SysOperationLogMapper sysOperationLogMapper;

    /**
     * 构造日志查询服务实现。
     *
     * @param sysOperationLogMapper 操作日志 Mapper
     */
    public OperationLogServiceImpl(SysOperationLogMapper sysOperationLogMapper) {
        this.sysOperationLogMapper = sysOperationLogMapper;
    }

    /**
     * 分页查询操作日志：时间条件解析失败时静默忽略该条件而不抛异常，按 ID 倒序展示最新记录。
     */
    @Override
    public PageResult<OperationLogVO> pageLogs(OperationLogQueryReq query) {
        long pageNum = query.getPageNum() == null || query.getPageNum() < 1 ? 1L : query.getPageNum();
        long pageSize = query.getPageSize() == null || query.getPageSize() < 1
                ? 10L : Math.min(query.getPageSize(), 100L);

        LambdaQueryWrapper<SysOperationLog> wrapper = buildQueryWrapper(query);
        wrapper.orderByDesc(SysOperationLog::getId);

        Page<SysOperationLog> page = sysOperationLogMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        List<OperationLogVO> voList = page.getRecords().stream()
                .map(this::toVO)
                .collect(Collectors.toList());
        return PageResult.of(voList, page.getTotal(), page.getCurrent(), page.getSize());
    }

    /**
     * 构造与分页查询完全一致的日志筛选条件（供 Excel 导出服务复用，避免口径漂移）。
     *
     * @param query 查询参数（支持 username / module / status / startTime / endTime）
     * @return MyBatis-Plus 条件构造器（未包含排序与分页）
     */
    public LambdaQueryWrapper<SysOperationLog> buildQueryWrapper(OperationLogQueryReq query) {
        LambdaQueryWrapper<SysOperationLog> wrapper = new LambdaQueryWrapper<>();
        if (query == null) {
            return wrapper;
        }
        LocalDateTime startTime = parseDateTime(query.getStartTime(), false);
        LocalDateTime endTime = parseDateTime(query.getEndTime(), true);

        if (StringUtils.hasText(query.getUsername())) {
            wrapper.like(SysOperationLog::getUsername, query.getUsername().trim());
        }
        if (StringUtils.hasText(query.getModule())) {
            wrapper.like(SysOperationLog::getModule, query.getModule().trim());
        }
        if (StringUtils.hasText(query.getStatus())) {
            wrapper.eq(SysOperationLog::getStatus, query.getStatus().trim().toUpperCase());
        }
        if (startTime != null) {
            wrapper.ge(SysOperationLog::getCreatedAt, startTime);
        }
        if (endTime != null) {
            wrapper.le(SysOperationLog::getCreatedAt, endTime);
        }
        return wrapper;
    }

    /**
     * 解析日志时间筛选条件：兼容 yyyy-MM-dd（自动补 00:00:00 / 23:59:59）、
     * yyyy-MM-dd HH:mm:ss 与 ISO yyyy-MM-ddTHH:mm:ss 三种格式，非法值返回 null。
     */
    private LocalDateTime parseDateTime(String text, boolean isEnd) {
        if (!StringUtils.hasText(text)) {
            return null;
        }
        String trimmed = text.trim();
        try {
            if (DATE_ONLY_PATTERN.matcher(trimmed).matches()) {
                LocalDate date = LocalDate.parse(trimmed, DateTimeFormatter.ISO_LOCAL_DATE);
                return isEnd ? date.atTime(LocalTime.of(23, 59, 59)) : date.atStartOfDay();
            }
            try {
                return LocalDateTime.parse(trimmed, DATE_TIME_FORMATTER);
            } catch (DateTimeParseException ignored) {
                return LocalDateTime.parse(trimmed, DateTimeFormatter.ISO_LOCAL_DATE_TIME);
            }
        } catch (DateTimeParseException | IllegalArgumentException e) {
            log.debug("忽略非法日志时间筛选参数: text={}", trimmed);
            return null;
        }
    }

    /** SysOperationLog 实体转 OperationLogVO。 */
    private OperationLogVO toVO(SysOperationLog entity) {
        OperationLogVO vo = new OperationLogVO();
        vo.setId(entity.getId());
        vo.setRequestId(entity.getRequestId());
        vo.setUsername(entity.getUsername());
        vo.setModule(entity.getModule());
        vo.setAction(entity.getAction());
        vo.setHttpMethod(entity.getHttpMethod());
        vo.setRequestUri(entity.getRequestUri());
        vo.setRequestIp(entity.getRequestIp());
        vo.setStatus(entity.getStatus());
        vo.setCostMs(entity.getCostMs());
        vo.setErrorMsg(LogErrorSanitizer.sanitizeForOutput(entity.getErrorMsg(), entity.getRequestId()));
        vo.setCreatedAt(entity.getCreatedAt());
        return vo;
    }
}
