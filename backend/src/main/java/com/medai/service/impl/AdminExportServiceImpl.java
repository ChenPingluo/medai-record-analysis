package com.medai.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.medai.common.context.UserContext;
import com.medai.common.exception.BusinessException;
import com.medai.common.result.ErrorCode;
import com.medai.common.util.LogErrorSanitizer;
import com.medai.dto.admin.vo.AdminDashboardVO;
import com.medai.dto.log.OperationLogQueryReq;
import com.medai.entity.SysOperationLog;
import com.medai.mapper.SysOperationLogMapper;
import com.medai.service.AdminDashboardService;
import com.medai.service.AdminExportService;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 后台 Excel 导出服务实现（复用 Apache POI 5.2.5 XSSFWorkbook，try-with-resources 安全释放资源）。
 */
@Service
public class AdminExportServiceImpl implements AdminExportService {

    private static final int MAX_LOG_EXPORT_ROWS = 5000;
    private static final ZoneId BEIJING_ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter FILE_TS_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final DateTimeFormatter DATE_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final OperationLogServiceImpl operationLogServiceImpl;
    private final SysOperationLogMapper sysOperationLogMapper;
    private final AdminDashboardService adminDashboardService;

    /**
     * 构造 Excel 导出服务。
     */
    public AdminExportServiceImpl(OperationLogServiceImpl operationLogServiceImpl,
                                  SysOperationLogMapper sysOperationLogMapper,
                                  AdminDashboardService adminDashboardService) {
        this.operationLogServiceImpl = operationLogServiceImpl;
        this.sysOperationLogMapper = sysOperationLogMapper;
        this.adminDashboardService = adminDashboardService;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public ExportFile exportOperationLogs(OperationLogQueryReq query) {
        LambdaQueryWrapper<SysOperationLog> wrapper = operationLogServiceImpl.buildQueryWrapper(query);
        wrapper.orderByDesc(SysOperationLog::getId).last("LIMIT " + MAX_LOG_EXPORT_ROWS);
        List<SysOperationLog> logs = sysOperationLogMapper.selectList(wrapper);
        if (logs == null) {
            logs = List.of();
        }

        String[] headers = {
                "序号", "RequestId", "操作人", "功能模块", "操作描述",
                "HTTP方法", "请求URI", "客户端IP", "执行状态", "耗时(ms)", "异常摘要", "记录时间"
        };
        int[] widths = {8, 28, 16, 16, 30, 12, 34, 18, 12, 12, 42, 22};

        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("操作与异常日志");
            CellStyle headerStyle = createHeaderStyle(wb);
            CellStyle textStyle = createDataStyle(wb, HorizontalAlignment.LEFT);
            CellStyle centerStyle = createDataStyle(wb, HorizontalAlignment.CENTER);
            CellStyle numberStyle = createDataStyle(wb, HorizontalAlignment.RIGHT);

            writeHeaderRow(sheet, headers, widths, headerStyle);

            for (int i = 0; i < logs.size(); i++) {
                SysOperationLog item = logs.get(i);
                Row row = sheet.createRow(i + 1);
                setNumberCell(row, 0, i + 1, centerStyle);
                setTextCell(row, 1, item.getRequestId(), textStyle);
                setTextCell(row, 2, item.getUsername(), textStyle);
                setTextCell(row, 3, item.getModule(), textStyle);
                setTextCell(row, 4, item.getAction(), textStyle);
                setTextCell(row, 5, item.getHttpMethod(), centerStyle);
                setTextCell(row, 6, item.getRequestUri(), textStyle);
                setTextCell(row, 7, item.getRequestIp(), textStyle);
                setTextCell(row, 8, item.getStatus(), centerStyle);
                setNumberCell(row, 9, item.getCostMs() != null ? item.getCostMs() : 0, numberStyle);
                setTextCell(row, 10, LogErrorSanitizer.sanitizeForOutput(item.getErrorMsg(), item.getRequestId()), textStyle);
                String timeText = item.getCreatedAt() != null ? item.getCreatedAt().format(DATE_TIME_FORMAT) : "";
                setTextCell(row, 11, timeText, centerStyle);
            }

            wb.write(out);
            String fileName = "operation-logs-" + LocalDateTime.now(BEIJING_ZONE).format(FILE_TS_FORMAT) + ".xlsx";
            return new ExportFile(fileName, out.toByteArray());
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "生成操作日志 Excel 文件失败");
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public ExportFile exportQcSummary() {
        AdminDashboardVO dashboard = adminDashboardService.getDashboard();
        LocalDateTime now = LocalDateTime.now(BEIJING_ZONE);
        String exportTime = now.format(DATE_TIME_FORMAT);
        String exporter = formatExporter();

        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle headerStyle = createHeaderStyle(wb);
            CellStyle textStyle = createDataStyle(wb, HorizontalAlignment.LEFT);
            CellStyle centerStyle = createDataStyle(wb, HorizontalAlignment.CENTER);
            CellStyle numberStyle = createDataStyle(wb, HorizontalAlignment.RIGHT);

            writeOverviewSheet(wb, dashboard, exportTime, exporter, headerStyle, textStyle, centerStyle);
            writeDepartmentSheet(wb, dashboard.getDepartmentQcStats(), headerStyle, textStyle, numberStyle, centerStyle);
            writeDoctorWorkloadSheet(wb, dashboard.getDoctorWorkload(), headerStyle, textStyle, numberStyle, centerStyle);
            writeTopIssuesSheet(wb, dashboard.getTopQcIssues(), headerStyle, textStyle, numberStyle, centerStyle);

            wb.write(out);
            String fileName = "qc-admin-summary-" + now.format(FILE_TS_FORMAT) + ".xlsx";
            return new ExportFile(fileName, out.toByteArray());
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "生成全院质控汇总 Excel 文件失败");
        }
    }

    /** 写入工作表 1：全院运行概览。 */
    private void writeOverviewSheet(XSSFWorkbook wb, AdminDashboardVO dashboard,
                                    String exportTime, String exporter,
                                    CellStyle headerStyle, CellStyle textStyle, CellStyle centerStyle) {
        Sheet sheet = wb.createSheet("全院运行概览");
        String[] headers = {"指标类别", "指标名称", "指标值", "统计说明"};
        int[] widths = {18, 28, 24, 42};
        writeHeaderRow(sheet, headers, widths, headerStyle);

        AdminDashboardVO.SystemOverview sys = dashboard.getSystemOverview() != null
                ? dashboard.getSystemOverview() : new AdminDashboardVO.SystemOverview();
        AdminDashboardVO.AiOverview ai = dashboard.getAiOverview() != null
                ? dashboard.getAiOverview() : new AdminDashboardVO.AiOverview();

        int rowIdx = 1;
        rowIdx = writeOverviewRow(sheet, rowIdx, "导出信息", "导出时间", exportTime, "北京时间", textStyle, centerStyle);
        rowIdx = writeOverviewRow(sheet, rowIdx, "导出信息", "导出管理员", exporter, "当前操作人", textStyle, centerStyle);
        rowIdx = writeOverviewRow(sheet, rowIdx, "用户与角色", "系统用户总数", sys.getTotalUsers(), "含启用与停用", textStyle, centerStyle);
        rowIdx = writeOverviewRow(sheet, rowIdx, "用户与角色", "医生总数", sys.getTotalDoctors(), "含停用医生", textStyle, centerStyle);
        rowIdx = writeOverviewRow(sheet, rowIdx, "用户与角色", "启用医生数", sys.getActiveDoctors(), "status = 1", textStyle, centerStyle);
        rowIdx = writeOverviewRow(sheet, rowIdx, "用户与角色", "管理员数", sys.getAdminCount(), "role = ADMIN", textStyle, centerStyle);
        rowIdx = writeOverviewRow(sheet, rowIdx, "用户与角色", "已禁用账号数", sys.getDisabledUsers(), "status = 0", textStyle, centerStyle);
        rowIdx = writeOverviewRow(sheet, rowIdx, "病历与归档", "在用患者数", sys.getTotalPatients(), "deleted = 0", textStyle, centerStyle);
        rowIdx = writeOverviewRow(sheet, rowIdx, "病历与归档", "在用病历数", sys.getTotalRecords(), "deleted = 0", textStyle, centerStyle);
        rowIdx = writeOverviewRow(sheet, rowIdx, "病历与归档", "待复核病历数", sys.getPendingReviewRecords(), "PENDING_REVIEW", textStyle, centerStyle);
        rowIdx = writeOverviewRow(sheet, rowIdx, "病历与归档", "已归档病历数", sys.getReviewedRecords(), "REVIEWED", textStyle, centerStyle);
        rowIdx = writeOverviewRow(sheet, rowIdx, "病历与归档", "全院病历归档率(%)", sys.getArchiveRate(), "已归档/在用病历数", textStyle, centerStyle);
        rowIdx = writeOverviewRow(sheet, rowIdx, "病历与归档", "全院平均质控分", sys.getAvgQcScore(), "当前有效报告，排除未验证的演示分数，空样本留空", textStyle, centerStyle);
        rowIdx = writeOverviewRow(sheet, rowIdx, "回收站", "已删除患者数", sys.getDeletedPatients(), "deleted = 1", textStyle, centerStyle);
        rowIdx = writeOverviewRow(sheet, rowIdx, "回收站", "已删除病历数", sys.getDeletedRecords(), "deleted = 1", textStyle, centerStyle);
        rowIdx = writeOverviewRow(sheet, rowIdx, "AI运行状态", "AI运行模式", ai.isMockEnabled() ? "Mock 演示" : "DeepSeek 实时", "deepseek.mock-enabled", textStyle, centerStyle);
        rowIdx = writeOverviewRow(sheet, rowIdx, "AI运行状态", "生效模型名称", ai.getEffectiveModelName(), "统一模型解析器输出", textStyle, centerStyle);
        rowIdx = writeOverviewRow(sheet, rowIdx, "AI运行状态", "模型配置来源", ai.getModelSourceLabel(), "TEMPLATE > ENV > DEFAULT", textStyle, centerStyle);
        rowIdx = writeOverviewRow(sheet, rowIdx, "AI运行状态", "累计生成报告总数", ai.getTotalAnalyses(), "含历史及已删病历报告", textStyle, centerStyle);
        rowIdx = writeOverviewRow(sheet, rowIdx, "AI运行状态", "近7日生成报告数", ai.getRecent7dAnalyses(), "北京时间近7日", textStyle, centerStyle);
        rowIdx = writeOverviewRow(sheet, rowIdx, "AI运行状态", "近7日REAL报告数", ai.getRealAnalysisCount(), "source = REAL", textStyle, centerStyle);
        rowIdx = writeOverviewRow(sheet, rowIdx, "AI运行状态", "近7日MOCK报告数", ai.getMockAnalysisCount(), "source = MOCK", textStyle, centerStyle);
        rowIdx = writeOverviewRow(sheet, rowIdx, "AI运行状态", "近7日平均耗时(ms)",
                ai.getAvgDurationMs() != null ? ai.getAvgDurationMs() : "-", "排除未验证的演示耗时，无样本时显示-", textStyle, centerStyle);
        rowIdx = writeOverviewRow(sheet, rowIdx, "AI运行状态", "累计AI问答消息数", ai.getTotalChatMessages(), "user与assistant各计一条", textStyle, centerStyle);
        rowIdx = writeOverviewRow(sheet, rowIdx, "AI运行状态", "近7日AI问答消息数", ai.getRecent7dChatMessages(), "北京时间近7日", textStyle, centerStyle);
        rowIdx = writeOverviewRow(sheet, rowIdx, "日志审计", "近7日操作日志数", ai.getRecent7dLogCount(), "sys_operation_log", textStyle, centerStyle);
        rowIdx = writeOverviewRow(sheet, rowIdx, "日志审计", "近7日失败日志数", ai.getRecent7dFailCount(), "status = FAIL", textStyle, centerStyle);
        writeOverviewRow(sheet, rowIdx, "日志审计", "近7日操作日志失败占比(%)", ai.getRecent7dFailRate(), "失败日志/总日志", textStyle, centerStyle);
    }

    /** 写入工作表 2：各科室质控统计。 */
    private void writeDepartmentSheet(XSSFWorkbook wb,
                                      List<AdminDashboardVO.DepartmentQcStatItem> stats,
                                      CellStyle headerStyle, CellStyle textStyle,
                                      CellStyle numberStyle, CellStyle centerStyle) {
        Sheet sheet = wb.createSheet("各科室质控统计");
        String[] headers = {"科室名称", "病历总数", "待复核数", "已归档数", "归档率(%)", "高风险数", "平均质控分"};
        int[] widths = {24, 14, 14, 14, 14, 14, 14};
        writeHeaderRow(sheet, headers, widths, headerStyle);

        if (stats == null) {
            return;
        }
        for (int i = 0; i < stats.size(); i++) {
            AdminDashboardVO.DepartmentQcStatItem item = stats.get(i);
            Row row = sheet.createRow(i + 1);
            setTextCell(row, 0, item.getDepartment(), textStyle);
            setNumberCell(row, 1, item.getRecordCount(), numberStyle);
            setNumberCell(row, 2, item.getPendingReviewCount(), numberStyle);
            setNumberCell(row, 3, item.getReviewedCount(), numberStyle);
            setNumberCell(row, 4, item.getArchiveRate(), numberStyle);
            setNumberCell(row, 5, item.getHighRiskCount(), numberStyle);
            if (item.getAvgQcScore() != null) {
                setNumberCell(row, 6, item.getAvgQcScore(), numberStyle);
            } else {
                setTextCell(row, 6, "-", centerStyle);
            }
        }
    }

    /** 写入工作表 3：医生在管工作量。 */
    private void writeDoctorWorkloadSheet(XSSFWorkbook wb,
                                          List<AdminDashboardVO.DoctorWorkloadItem> doctors,
                                          CellStyle headerStyle, CellStyle textStyle,
                                          CellStyle numberStyle, CellStyle centerStyle) {
        Sheet sheet = wb.createSheet("医生在管工作量");
        String[] headers = {"医生账号", "真实姓名", "科室", "账号状态", "名下患者数", "负责病历数", "已归档数", "归档率(%)", "平均质控分"};
        int[] widths = {18, 16, 20, 12, 14, 14, 14, 14, 14};
        writeHeaderRow(sheet, headers, widths, headerStyle);

        if (doctors == null) {
            return;
        }
        for (int i = 0; i < doctors.size(); i++) {
            AdminDashboardVO.DoctorWorkloadItem item = doctors.get(i);
            Row row = sheet.createRow(i + 1);
            setTextCell(row, 0, item.getUsername(), textStyle);
            setTextCell(row, 1, item.getRealName(), textStyle);
            setTextCell(row, 2, item.getDepartment(), textStyle);
            String statusText = (item.getStatus() != null && item.getStatus() == 1) ? "启用" : "停用";
            setTextCell(row, 3, statusText, centerStyle);
            setNumberCell(row, 4, item.getPatientCount(), numberStyle);
            setNumberCell(row, 5, item.getRecordCount(), numberStyle);
            setNumberCell(row, 6, item.getReviewedCount(), numberStyle);
            setNumberCell(row, 7, item.getArchiveRate(), numberStyle);
            if (item.getAvgQcScore() != null) {
                setNumberCell(row, 8, item.getAvgQcScore(), numberStyle);
            } else {
                setTextCell(row, 8, "-", centerStyle);
            }
        }
    }

    /** 写入工作表 4：高频质控缺陷汇总（含处置率）。 */
    private void writeTopIssuesSheet(XSSFWorkbook wb,
                                     List<AdminDashboardVO.TopQcIssueItem> issues,
                                     CellStyle headerStyle, CellStyle textStyle,
                                     CellStyle numberStyle, CellStyle centerStyle) {
        Sheet sheet = wb.createSheet("高频质控缺陷汇总");
        String[] headers = {"规则编码", "缺陷标题", "来源", "严重度", "命中次数", "未处置数", "处置率(%)"};
        int[] widths = {24, 38, 12, 12, 12, 12, 14};
        writeHeaderRow(sheet, headers, widths, headerStyle);

        if (issues == null) {
            return;
        }
        for (int i = 0; i < issues.size(); i++) {
            AdminDashboardVO.TopQcIssueItem item = issues.get(i);
            Row row = sheet.createRow(i + 1);
            setTextCell(row, 0, item.getRuleCode(), textStyle);
            setTextCell(row, 1, item.getTitle(), textStyle);
            setTextCell(row, 2, formatIssueSource(item.getIssueSource()), centerStyle);
            setTextCell(row, 3, item.getSeverity(), centerStyle);
            setNumberCell(row, 4, item.getTotalCount(), numberStyle);
            setNumberCell(row, 5, item.getOpenCount(), numberStyle);
            long handledCount = Math.max(0L, item.getTotalCount() - item.getOpenCount());
            double handleRate = AdminDashboardServiceImpl.calcPercent(handledCount, item.getTotalCount());
            setNumberCell(row, 6, handleRate, numberStyle);
        }
    }

    private int writeOverviewRow(Sheet sheet, int rowIdx, String category, String label,
                                 Object value, String note, CellStyle textStyle, CellStyle centerStyle) {
        Row row = sheet.createRow(rowIdx);
        setTextCell(row, 0, category, textStyle);
        setTextCell(row, 1, label, textStyle);
        if (value instanceof Number num) {
            setNumberCell(row, 2, num.doubleValue(), centerStyle);
        } else {
            setTextCell(row, 2, value != null ? String.valueOf(value) : "", centerStyle);
        }
        setTextCell(row, 3, note, textStyle);
        return rowIdx + 1;
    }

    private void writeHeaderRow(Sheet sheet, String[] headers, int[] widths, CellStyle headerStyle) {
        Row headerRow = sheet.createRow(0);
        headerRow.setHeightInPoints(24);
        for (int i = 0; i < headers.length; i++) {
            Cell cell = headerRow.createCell(i);
            cell.setCellValue(headers[i]);
            cell.setCellStyle(headerStyle);
            sheet.setColumnWidth(i, widths[i] * 256);
        }
        sheet.createFreezePane(0, 1);
    }

    private CellStyle createHeaderStyle(XSSFWorkbook wb) {
        CellStyle style = wb.createCellStyle();
        style.setFillForegroundColor(IndexedColors.INDIGO.getIndex());
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        style.setAlignment(HorizontalAlignment.CENTER);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        setThinBorders(style);
        Font font = wb.createFont();
        font.setBold(true);
        font.setColor(IndexedColors.WHITE.getIndex());
        style.setFont(font);
        return style;
    }

    private CellStyle createDataStyle(XSSFWorkbook wb, HorizontalAlignment alignment) {
        CellStyle style = wb.createCellStyle();
        style.setAlignment(alignment);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        setThinBorders(style);
        return style;
    }

    private void setThinBorders(CellStyle style) {
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
    }

    /** 写入文本单元格（POI 默认设为 STRING 类型，不会按公式求值）。 */
    private void setTextCell(Row row, int col, String value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(value != null ? value : "");
        cell.setCellStyle(style);
    }

    private void setNumberCell(Row row, int col, double value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(value);
        cell.setCellStyle(style);
    }

    private String formatIssueSource(String source) {
        if ("RULE".equalsIgnoreCase(source)) {
            return "规则";
        }
        if ("AI".equalsIgnoreCase(source)) {
            return "AI";
        }
        return source != null ? source : "";
    }

    private String formatExporter() {
        String realName = UserContext.getRealName();
        String username = UserContext.getUsername();
        if (StringUtils.hasText(realName) && StringUtils.hasText(username)) {
            return realName + " (" + username + ")";
        }
        if (StringUtils.hasText(username)) {
            return username;
        }
        return StringUtils.hasText(realName) ? realName : "system";
    }
}
