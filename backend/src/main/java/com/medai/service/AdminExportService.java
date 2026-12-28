package com.medai.service;

import com.medai.dto.log.OperationLogQueryReq;

/**
 * 后台管理中心 Excel 导出服务接口（操作审计日志与全院质控汇总报表）。
 */
public interface AdminExportService {

    /**
     * 按筛选条件导出操作与异常日志 Excel（最多最新 5000 条，空结果保留表头）。
     *
     * @param query 筛选参数（与日志分页接口完全一致）
     * @return 文件名与 .xlsx 二进制内容
     */
    ExportFile exportOperationLogs(OperationLogQueryReq query);

    /**
     * 导出全院质控与 AI 运行汇总报表 Excel（固定 4 个工作表）。
     *
     * @return 文件名与 .xlsx 二进制内容
     */
    ExportFile exportQcSummary();

    /** 导出文件载体（文件名 + 二进制字节内容）。 */
    record ExportFile(String fileName, byte[] content) {
    }
}
