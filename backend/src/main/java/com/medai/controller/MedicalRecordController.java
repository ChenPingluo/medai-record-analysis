package com.medai.controller;

import com.medai.common.annotation.OperationLog;
import com.medai.common.result.PageResult;
import com.medai.common.result.Result;
import com.medai.dto.record.CreateRecordReq;
import com.medai.dto.record.CreateRecordVO;
import com.medai.dto.record.FileParseVO;
import com.medai.dto.record.RecordDetailVO;
import com.medai.dto.record.RecordListItemVO;
import com.medai.dto.record.RecordVersionVO;
import com.medai.dto.record.UpdateRecordReq;
import com.medai.dto.record.UpdateRecordVO;
import com.medai.service.FileParseService;
import com.medai.service.MedicalRecordService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * 病历与版本管理控制器（成员 B）。
 *
 * <p>类级路径为 /api，同时承接 /records/** 与 /versions/{versionId}（不含成员 C 的 /analyses 接口）。</p>
 */
@RestController
@RequestMapping("/api")
public class MedicalRecordController {

    private final MedicalRecordService medicalRecordService;
    private final FileParseService fileParseService;

    /**
     * 构造病历控制器。
     *
     * @param medicalRecordService 病历业务服务
     * @param fileParseService     文件解析服务
     */
    public MedicalRecordController(MedicalRecordService medicalRecordService,
                                   FileParseService fileParseService) {
        this.medicalRecordService = medicalRecordService;
        this.fileParseService = fileParseService;
    }

    /**
     * 上传并解析病历文件（.txt / .pdf / .docx），仅返回提取文本不落库。
     *
     * @param file 上传文件
     * @return 解析出的文本与字数统计
     */
    @PostMapping("/records/parse-file")
    @OperationLog(module = "病历管理", action = "解析病历文件")
    public Result<FileParseVO> parseFile(@RequestParam("file") MultipartFile file) {
        return Result.ok("解析成功", fileParseService.parseFile(file));
    }

    /**
     * 多条件分页查询病历列表。
     *
     * @param pageNum    页码
     * @param pageSize   每页大小
     * @param keyword    关键字
     * @param department 科室
     * @param status     状态
     * @param riskLevel  风险等级
     * @param patientId  患者 ID
     * @return 病历分页结果
     */
    @GetMapping("/records")
    public Result<PageResult<RecordListItemVO>> pageRecords(@RequestParam(defaultValue = "1") Long pageNum,
                                                           @RequestParam(defaultValue = "10") Long pageSize,
                                                           @RequestParam(required = false) String keyword,
                                                           @RequestParam(required = false) String department,
                                                           @RequestParam(required = false) String status,
                                                           @RequestParam(required = false) String riskLevel,
                                                           @RequestParam(required = false) Long patientId) {
        return Result.ok(medicalRecordService.pageRecords(pageNum, pageSize, keyword, department, status, riskLevel, patientId));
    }

    /**
     * 新建病历（同时创建 v1 版本）。
     *
     * @param req 新建病历参数
     * @return 病历 ID 与初始版本信息
     */
    @PostMapping("/records")
    @OperationLog(module = "病历管理", action = "新建病历")
    public Result<CreateRecordVO> createRecord(@Valid @RequestBody CreateRecordReq req) {
        return Result.ok("创建成功", medicalRecordService.createRecord(req));
    }

    /**
     * 获取病历详情（含当前原文与脱敏患者信息）。
     *
     * @param id 病历 ID
     * @return 病历详情 VO
     */
    @GetMapping("/records/{id}")
    public Result<RecordDetailVO> getRecord(@PathVariable("id") Long id) {
        return Result.ok(medicalRecordService.getRecord(id));
    }

    /**
     * 修改病历（按 SHA-256 判断是否生成新版本）。
     *
     * @param id  病历 ID
     * @param req 修改参数
     * @return 保存后的版本与状态信息
     */
    @PutMapping("/records/{id}")
    @OperationLog(module = "病历管理", action = "修改病历版本")
    public Result<UpdateRecordVO> updateRecord(@PathVariable("id") Long id,
                                               @Valid @RequestBody UpdateRecordReq req) {
        return Result.ok("保存成功", medicalRecordService.updateRecord(id, req));
    }

    /**
     * 软删除病历。
     *
     * @param id 病历 ID
     * @return 删除结果提示
     */
    @DeleteMapping("/records/{id}")
    @OperationLog(module = "病历管理", action = "删除病历")
    public Result<Void> deleteRecord(@PathVariable("id") Long id) {
        medicalRecordService.deleteRecord(id);
        return Result.ok("删除成功", null);
    }

    /**
     * 查询病历历史版本列表。
     *
     * @param id 病历 ID
     * @return 版本列表（含各版本报告关联信息）
     */
    @GetMapping("/records/{id}/versions")
    public Result<List<RecordVersionVO>> listVersions(@PathVariable("id") Long id) {
        return Result.ok(medicalRecordService.listVersions(id));
    }

    /**
     * 查询指定版本详情（按所属病历校验归属权）。
     *
     * @param versionId 版本 ID
     * @return 版本完整信息
     */
    @GetMapping("/versions/{versionId}")
    public Result<RecordVersionVO> getVersion(@PathVariable("versionId") Long versionId) {
        return Result.ok(medicalRecordService.getVersion(versionId));
    }
}
