package com.medai.controller;

import com.medai.common.annotation.OperationLog;
import com.medai.common.result.PageResult;
import com.medai.common.result.Result;
import com.medai.dto.patient.CreatePatientReq;
import com.medai.dto.patient.PatientVO;
import com.medai.dto.patient.UpdatePatientReq;
import com.medai.dto.record.RecordListItemVO;
import com.medai.service.PatientService;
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

import java.util.List;

/**
 * 患者档案管理控制器（成员 B）。
 *
 * <p>仅负责参数校验与路由分发，业务规则、归属校验与事务均在 PatientService 中实现。</p>
 */
@RestController
@RequestMapping("/api/patients")
public class PatientController {

    private final PatientService patientService;

    /**
     * 构造患者控制器。
     *
     * @param patientService 患者业务服务
     */
    public PatientController(PatientService patientService) {
        this.patientService = patientService;
    }

    /**
     * 分页查询患者列表。
     *
     * @param pageNum   页码（默认 1）
     * @param pageSize  每页大小（默认 10）
     * @param keyword   搜索关键字（姓名/编号/手机号）
     * @return 患者分页数据
     */
    @GetMapping("")
    public Result<PageResult<PatientVO>> pagePatients(@RequestParam(defaultValue = "1") Long pageNum,
                                                     @RequestParam(defaultValue = "10") Long pageSize,
                                                     @RequestParam(required = false) String keyword) {
        return Result.ok(patientService.pagePatients(pageNum, pageSize, keyword));
    }

    /**
     * 查询患者档案详情。
     *
     * @param id 患者 ID
     * @return 患者详情
     */
    @GetMapping("/{id}")
    public Result<PatientVO> getPatient(@PathVariable("id") Long id) {
        return Result.ok(patientService.getPatient(id));
    }

    /**
     * 新建患者档案。
     *
     * @param req 新建患者请求体
     * @return 创建后的患者 VO
     */
    @PostMapping("")
    @OperationLog(module = "患者管理", action = "新建患者")
    public Result<PatientVO> createPatient(@Valid @RequestBody CreatePatientReq req) {
        return Result.ok("创建成功", patientService.createPatient(req));
    }

    /**
     * 修改患者档案。
     *
     * @param id  患者 ID
     * @param req 修改患者请求体
     * @return 修改后的患者 VO
     */
    @PutMapping("/{id}")
    @OperationLog(module = "患者管理", action = "修改患者档案")
    public Result<PatientVO> updatePatient(@PathVariable("id") Long id,
                                           @Valid @RequestBody UpdatePatientReq req) {
        return Result.ok("修改成功", patientService.updatePatient(id, req));
    }

    /**
     * 删除患者档案（软删除，存在关联病历时拒绝删除）。
     *
     * @param id 患者 ID
     * @return 删除结果提示
     */
    @DeleteMapping("/{id}")
    @OperationLog(module = "患者管理", action = "删除患者")
    public Result<Void> deletePatient(@PathVariable("id") Long id) {
        patientService.deletePatient(id);
        return Result.ok("删除成功", null);
    }

    /**
     * 查询指定患者的历史病历列表（按就诊日期倒序）。
     *
     * @param id 患者 ID
     * @return 该患者名下病历简要列表
     */
    @GetMapping("/{id}/records")
    public Result<List<RecordListItemVO>> listPatientRecords(@PathVariable("id") Long id) {
        return Result.ok(patientService.listPatientRecords(id));
    }
}
