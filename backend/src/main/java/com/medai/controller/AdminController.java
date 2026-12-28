package com.medai.controller;

import com.medai.common.annotation.OperationLog;
import com.medai.common.annotation.RequireAdmin;
import com.medai.common.result.PageResult;
import com.medai.common.result.Result;
import com.medai.dto.admin.req.AssignPatientOwnerReq;
import com.medai.dto.admin.req.TransferUserDataReq;
import com.medai.dto.admin.vo.AdminDashboardVO;
import com.medai.dto.admin.vo.AssignPatientOwnerVO;
import com.medai.dto.admin.vo.DeletedPatientVO;
import com.medai.dto.admin.vo.DeletedRecordVO;
import com.medai.dto.admin.vo.PatientOwnershipSummaryVO;
import com.medai.dto.admin.vo.RestoreResultVO;
import com.medai.dto.admin.vo.TransferUserDataVO;
import com.medai.dto.admin.vo.UserOwnershipSummaryVO;
import com.medai.dto.log.OperationLogQueryReq;
import com.medai.service.AdminDashboardService;
import com.medai.service.AdminExportService;
import com.medai.service.AdminRecycleService;
import com.medai.service.AdminTransferService;
import jakarta.validation.Valid;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * 后台管理中心统一控制器（类级 @RequireAdmin，仅管理员可访问，承接 /api/admin/** 全部 11 个接口）。
 */
@RequireAdmin
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private static final String XLSX_CONTENT_TYPE =
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private final AdminDashboardService adminDashboardService;
    private final AdminRecycleService adminRecycleService;
    private final AdminTransferService adminTransferService;
    private final AdminExportService adminExportService;

    /**
     * 构造后台管理中心控制器。
     */
    public AdminController(AdminDashboardService adminDashboardService,
                           AdminRecycleService adminRecycleService,
                           AdminTransferService adminTransferService,
                           AdminExportService adminExportService) {
        this.adminDashboardService = adminDashboardService;
        this.adminRecycleService = adminRecycleService;
        this.adminTransferService = adminTransferService;
        this.adminExportService = adminExportService;
    }

    /**
     * 获取管理端总控台 7 大区块统计数据。
     */
    @GetMapping("/dashboard")
    public Result<AdminDashboardVO> getDashboard() {
        return Result.ok(adminDashboardService.getDashboard());
    }

    /**
     * 分页查询回收站已逻辑删除患者（默认脱敏）。
     */
    @GetMapping("/recycle-bin/patients")
    public Result<PageResult<DeletedPatientVO>> pageDeletedPatients(
            @RequestParam(defaultValue = "1") Long pageNum,
            @RequestParam(defaultValue = "10") Long pageSize,
            @RequestParam(required = false) String keyword) {
        return Result.ok(adminRecycleService.pageDeletedPatients(pageNum, pageSize, keyword));
    }

    /**
     * 恢复已逻辑删除患者（不级联恢复病历；原归属账号已非医生角色时可通过 targetDoctorId 指定接管医生）。
     */
    @PostMapping("/recycle-bin/patients/{id}/restore")
    @OperationLog(module = "数据回收站", action = "恢复已删除患者")
    public Result<RestoreResultVO> restorePatient(
            @PathVariable Long id,
            @RequestParam(required = false) Long targetDoctorId) {
        return Result.ok(adminRecycleService.restorePatient(id, targetDoctorId));
    }

    /**
     * 分页查询回收站已逻辑删除病历。
     */
    @GetMapping("/recycle-bin/records")
    public Result<PageResult<DeletedRecordVO>> pageDeletedRecords(
            @RequestParam(defaultValue = "1") Long pageNum,
            @RequestParam(defaultValue = "10") Long pageSize,
            @RequestParam(required = false) String keyword) {
        return Result.ok(adminRecycleService.pageDeletedRecords(pageNum, pageSize, keyword));
    }

    /**
     * 恢复已逻辑删除病历（支持联带恢复患者及归属转交二次确认）。
     */
    @PostMapping("/recycle-bin/records/{id}/restore")
    @OperationLog(module = "数据回收站", action = "恢复已删除病历")
    public Result<RestoreResultVO> restoreRecord(
            @PathVariable Long id,
            @RequestParam(defaultValue = "false") boolean restorePatient,
            @RequestParam(required = false) Long confirmedDoctorId) {
        return Result.ok(adminRecycleService.restoreRecord(id, restorePatient, confirmedDoctorId));
    }

    /**
     * 查询医生名下可交接数据概览。
     */
    @GetMapping("/users/{id}/ownership-summary")
    public Result<UserOwnershipSummaryVO> getOwnershipSummary(@PathVariable Long id) {
        return Result.ok(adminTransferService.getOwnershipSummary(id));
    }

    /**
     * 批量交接源医生名下在用患者与在用病历。
     */
    @PostMapping("/users/{id}/transfer-data")
    @OperationLog(module = "用户管理", action = "批量交接医生数据")
    public Result<TransferUserDataVO> transferData(
            @PathVariable Long id,
            @Valid @RequestBody TransferUserDataReq req) {
        return Result.ok("数据交接成功", adminTransferService.transferData(id, req));
    }

    /**
     * 查询单个在用患者的归属纠正概览（用于纠正历史非医生名下遗留档案）。
     */
    @GetMapping("/patients/{id}/ownership-summary")
    public Result<PatientOwnershipSummaryVO> getPatientOwnershipSummary(@PathVariable Long id) {
        return Result.ok(adminTransferService.getPatientOwnershipSummary(id));
    }

    /**
     * 纠正非医生账号名下在用患者（及同归属在用病历）的归属医生，同事务记录审计日志。
     */
    @PostMapping("/patients/{id}/assign-owner")
    @OperationLog(module = "患者管理", action = "纠正患者归属")
    public Result<AssignPatientOwnerVO> assignPatientOwner(
            @PathVariable Long id,
            @Valid @RequestBody AssignPatientOwnerReq req) {
        return Result.ok("患者归属已纠正", adminTransferService.assignPatientOwner(id, req));
    }

    /**
     * 导出操作与异常日志 Excel（最多最新 5000 条，空结果保留表头）。
     */
    @GetMapping("/logs/export")
    @OperationLog(module = "日志管理", action = "导出操作日志Excel")
    public ResponseEntity<byte[]> exportOperationLogs(
            @RequestParam(required = false) String username,
            @RequestParam(required = false) String module,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String startTime,
            @RequestParam(required = false) String endTime) {
        OperationLogQueryReq query = new OperationLogQueryReq();
        query.setUsername(username);
        query.setModule(module);
        query.setStatus(status);
        query.setStartTime(startTime);
        query.setEndTime(endTime);
        // 先生成完整 Excel 字节流，确保任何异常均在提交二进制响应头前交由全局异常处理器返回 JSON
        AdminExportService.ExportFile file = adminExportService.exportOperationLogs(query);
        return buildExcelResponse(file);
    }

    /**
     * 导出全院质控汇总报表 Excel（固定 4 个工作表）。
     */
    @GetMapping("/reports/qc-summary/export")
    @OperationLog(module = "后台管理", action = "导出全院质控汇总报表")
    public ResponseEntity<byte[]> exportQcSummary() {
        AdminExportService.ExportFile file = adminExportService.exportQcSummary();
        return buildExcelResponse(file);
    }

    /** 构造携带 UTF-8 文件名与 X-Request-Id 的 Excel 二进制下载响应。 */
    private ResponseEntity<byte[]> buildExcelResponse(AdminExportService.ExportFile file) {
        String encodedName = URLEncoder.encode(file.fileName(), StandardCharsets.UTF_8).replace("+", "%20");
        String requestId = MDC.get("requestId");
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(XLSX_CONTENT_TYPE));
        headers.set(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + encodedName);
        if (StringUtils.hasText(requestId)) {
            headers.set("X-Request-Id", requestId);
        }
        headers.setContentLength(file.content().length);
        return ResponseEntity.ok().headers(headers).body(file.content());
    }
}
