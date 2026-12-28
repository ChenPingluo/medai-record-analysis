package com.medai.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.medai.dto.admin.vo.DeletedRecordVO;
import com.medai.entity.MedicalRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * MedicalRecord 数据访问 Mapper（含绕过逻辑删除的回收站原生 SQL 与交接/删除行锁 SQL）。
 */
@Mapper
public interface MedicalRecordMapper extends BaseMapper<MedicalRecord> {

    /**
     * 按主键加行级排他锁查询未删除病历（用于修订、分析、质控处置、复核归档等跨事务一致性保护）。
     *
     * @param id 病历主键 ID
     * @return 加锁后的病历实体，不存在或已删除返回 null
     */
    @Select("SELECT * FROM medical_record WHERE id = #{id} AND deleted = 0 FOR UPDATE")
    MedicalRecord selectByIdForUpdate(@Param("id") Long id);

    /**
     * 绕过逻辑删除查询病历原始行（含 deleted = 1）。
     *
     * @param id 病历 ID
     * @return 病历实体，不存在返回 null
     */
    @Select("SELECT * FROM medical_record WHERE id = #{id}")
    MedicalRecord selectRawById(@Param("id") Long id);

    /**
     * 绕过逻辑删除并加行级排他锁查询病历原始行。
     *
     * @param id 病历 ID
     * @return 加锁后的病历实体，不存在返回 null
     */
    @Select("SELECT * FROM medical_record WHERE id = #{id} FOR UPDATE")
    MedicalRecord selectRawByIdForUpdate(@Param("id") Long id);

    /**
     * 预读在用病历关联患者 ID 集合（无锁，用于交接前定位患者加锁范围）。
     *
     * @param doctorId 主管医生 ID
     * @return 患者 ID 列表
     */
    @Select("SELECT DISTINCT patient_id FROM medical_record WHERE doctor_id = #{doctorId} AND deleted = 0")
    List<Long> selectActivePatientIdsByDoctorId(@Param("doctorId") Long doctorId);

    /**
     * 按主管医生或关联患者集合主键升序锁定在用病历（供医生交接锁定检查）。
     *
     * @param doctorId   主管医生 ID
     * @param patientIds 关联患者 ID 集合（可为空）
     * @return 加锁后的在用病历列表
     */
    @Select({
            "<script>",
            "SELECT * FROM medical_record",
            "WHERE deleted = 0 AND (doctor_id = #{doctorId}",
            "<if test='patientIds != null and patientIds.size() > 0'>",
            "  OR patient_id IN",
            "  <foreach collection='patientIds' item='pid' open='(' separator=',' close=')'>#{pid}</foreach>",
            "</if>",
            ") ORDER BY id ASC FOR UPDATE",
            "</script>"
    })
    List<MedicalRecord> selectActiveForTransferLock(@Param("doctorId") Long doctorId,
                                                    @Param("patientIds") Collection<Long> patientIds);

    /**
     * 统计某患者名下未删除病历数（绕过 MP 自动逻辑条件，供删除患者加锁校验使用）。
     *
     * @param patientId 患者 ID
     * @return 在用病历数
     */
    @Select("SELECT COUNT(*) FROM medical_record WHERE patient_id = #{patientId} AND deleted = 0")
    long countActiveByPatientId(@Param("patientId") Long patientId);

    /**
     * 按患者主键查询全部未删除病历并按主键升序加排他锁（供在用患者归属纠正锁定检查）。
     *
     * @param patientId 患者 ID
     * @return 按 id 升序排列的在用病历列表
     */
    @Select("SELECT * FROM medical_record WHERE patient_id = #{patientId} AND deleted = 0 ORDER BY id ASC FOR UPDATE")
    List<MedicalRecord> selectActiveByPatientIdForUpdate(@Param("patientId") Long patientId);

    /**
     * 统计某患者名下由指定账号负责的在用病历数。
     *
     * @param patientId 患者 ID
     * @param doctorId  主管账号 ID
     * @return 在用病历数
     */
    @Select("SELECT COUNT(*) FROM medical_record WHERE patient_id = #{patientId} AND doctor_id = #{doctorId} AND deleted = 0")
    long countActiveByPatientIdAndDoctorId(@Param("patientId") Long patientId,
                                           @Param("doctorId") Long doctorId);

    /**
     * 统计某患者名下由非原归属账号负责的在用病历数（用于归属纠正冲突检测）。
     *
     * @param patientId 患者 ID
     * @param ownerId   患者当前归属账号 ID
     * @return 第三方负责的在用病历数
     */
    @Select("SELECT COUNT(*) FROM medical_record WHERE patient_id = #{patientId} AND doctor_id <> #{ownerId} AND deleted = 0")
    long countActiveByPatientIdAndOtherDoctor(@Param("patientId") Long patientId,
                                              @Param("ownerId") Long ownerId);

    /**
     * 统计某患者名下处于 ANALYZING 状态的在用病历数。
     *
     * @param patientId 患者 ID
     * @return 分析中病历数
     */
    @Select("SELECT COUNT(*) FROM medical_record WHERE patient_id = #{patientId} AND deleted = 0 AND status = 'ANALYZING'")
    long countAnalyzingByPatientId(@Param("patientId") Long patientId);

    /**
     * 统计某患者名下已逻辑删除病历数（绕过 @TableLogic）。
     *
     * @param patientId 患者 ID
     * @return 已删病历数
     */
    @Select("SELECT COUNT(*) FROM medical_record WHERE patient_id = #{patientId} AND deleted = 1")
    long countDeletedByPatientId(@Param("patientId") Long patientId);

    /**
     * 统计某医生名下在用病历数。
     *
     * @param doctorId 医生 ID
     * @return 在用病历数
     */
    @Select("SELECT COUNT(*) FROM medical_record WHERE doctor_id = #{doctorId} AND deleted = 0")
    long countActiveByDoctorId(@Param("doctorId") Long doctorId);

    /**
     * 统计某医生名下已逻辑删除病历数（绕过 @TableLogic）。
     *
     * @param doctorId 医生 ID
     * @return 已删病历数
     */
    @Select("SELECT COUNT(*) FROM medical_record WHERE doctor_id = #{doctorId} AND deleted = 1")
    long countDeletedByDoctorId(@Param("doctorId") Long doctorId);

    /**
     * 统计某医生名下处于 ANALYZING 状态的在用病历数。
     *
     * @param doctorId 医生 ID
     * @return 分析中病历数
     */
    @Select("SELECT COUNT(*) FROM medical_record WHERE doctor_id = #{doctorId} AND deleted = 0 AND status = 'ANALYZING'")
    long countAnalyzingByDoctorId(@Param("doctorId") Long doctorId);

    /**
     * 统计医生交接归属冲突病历数（两类异常并集去重）。
     *
     * @param doctorId 源医生 ID
     * @return 冲突在用病历数
     */
    @Select("SELECT COUNT(DISTINCT mr.id) FROM medical_record mr "
            + "JOIN patient_info p ON p.id = mr.patient_id "
            + "WHERE mr.deleted = 0 AND ("
            + "  (mr.doctor_id = #{doctorId} AND (p.creator_id <> #{doctorId} OR p.deleted = 1))"
            + "  OR (p.creator_id = #{doctorId} AND p.deleted = 0 AND mr.doctor_id <> #{doctorId})"
            + ")")
    long countOwnershipConflictsByDoctorId(@Param("doctorId") Long doctorId);

    /**
     * 批量统计指定患者集合各自名下已逻辑删除的病历数（绕过 @TableLogic）。
     *
     * @param patientIds 患者 ID 集合（须非空）
     * @return 每项含 patientId 与 cnt
     */
    @Select({
            "<script>",
            "SELECT patient_id AS patientId, COUNT(*) AS cnt",
            "FROM medical_record WHERE deleted = 1 AND patient_id IN",
            "<foreach collection='patientIds' item='pid' open='(' separator=',' close=')'>#{pid}</foreach>",
            "GROUP BY patient_id",
            "</script>"
    })
    List<Map<String, Object>> countDeletedByPatientIds(@Param("patientIds") Collection<Long> patientIds);

    /**
     * 分页查询已逻辑删除病历（绕过 @TableLogic），附带患者删除状态与医生姓名。
     *
     * @param keyword 模糊关键字（匹配病历编号 / 标题 / 患者姓名）
     * @param offset  偏移量
     * @param limit   条数上限
     * @return 已删病历 VO 列表
     */
    @Select({
            "<script>",
            "SELECT mr.id, mr.record_no, mr.title, mr.patient_id,",
            "       p.name AS patient_name,",
            "       CASE WHEN p.deleted = 1 THEN TRUE ELSE FALSE END AS patient_deleted,",
            "       mr.doctor_id, u.real_name AS doctor_name,",
            "       mr.department, mr.visit_type, mr.visit_date, mr.status,",
            "       mr.latest_risk_level, mr.updated_at AS deleted_at",
            "FROM medical_record mr",
            "LEFT JOIN patient_info p ON p.id = mr.patient_id",
            "LEFT JOIN sys_user u ON u.id = mr.doctor_id",
            "WHERE mr.deleted = 1",
            "<if test='keyword != null and keyword != \"\"'>",
            "  AND (mr.record_no LIKE CONCAT('%', #{keyword}, '%')",
            "       OR mr.title LIKE CONCAT('%', #{keyword}, '%')",
            "       OR p.name LIKE CONCAT('%', #{keyword}, '%'))",
            "</if>",
            "ORDER BY mr.updated_at DESC, mr.id DESC",
            "LIMIT #{offset}, #{limit}",
            "</script>"
    })
    List<DeletedRecordVO> selectDeletedList(@Param("keyword") String keyword,
                                            @Param("offset") long offset,
                                            @Param("limit") long limit);

    /**
     * 统计已逻辑删除病历总数（绕过 @TableLogic）。
     *
     * @param keyword 模糊关键字
     * @return 总条数
     */
    @Select({
            "<script>",
            "SELECT COUNT(*) FROM medical_record mr",
            "LEFT JOIN patient_info p ON p.id = mr.patient_id",
            "WHERE mr.deleted = 1",
            "<if test='keyword != null and keyword != \"\"'>",
            "  AND (mr.record_no LIKE CONCAT('%', #{keyword}, '%')",
            "       OR mr.title LIKE CONCAT('%', #{keyword}, '%')",
            "       OR p.name LIKE CONCAT('%', #{keyword}, '%'))",
            "</if>",
            "</script>"
    })
    long countDeleted(@Param("keyword") String keyword);

    /**
     * 条件恢复已逻辑删除病历（保持原 doctor_id，且要求非 ANALYZING）。
     *
     * @param id       病历 ID
     * @param doctorId 原归属医生 ID
     * @return 受影响行数（正常应恰好为 1）
     */
    @Update("UPDATE medical_record SET deleted = 0, updated_at = NOW() "
            + "WHERE id = #{id} AND deleted = 1 AND doctor_id = #{doctorId} AND status <> 'ANALYZING'")
    int restoreById(@Param("id") Long id, @Param("doctorId") Long doctorId);

    /**
     * 条件恢复已逻辑删除病历并同步变更为患者当前归属医生（要求非 ANALYZING）。
     *
     * @param id          病历 ID
     * @param oldDoctorId 原归属医生 ID
     * @param newDoctorId 确认后的患者当前归属医生 ID
     * @return 受影响行数（正常应恰好为 1）
     */
    @Update("UPDATE medical_record SET deleted = 0, doctor_id = #{newDoctorId}, updated_at = NOW() "
            + "WHERE id = #{id} AND deleted = 1 AND doctor_id = #{oldDoctorId} AND status <> 'ANALYZING'")
    int restoreByIdWithOwner(@Param("id") Long id,
                             @Param("oldDoctorId") Long oldDoctorId,
                             @Param("newDoctorId") Long newDoctorId);

    /**
     * 按前缀查询全部病历编号（绕过 @TableLogic 逻辑删除过滤，防止新建编号撞 uk_record_no 唯一索引）。
     *
     * @param prefix 编号前缀（如 MR20261227）
     * @return 含已删除行的全部匹配编号
     */
    @Select("SELECT record_no FROM medical_record WHERE record_no LIKE CONCAT(#{prefix}, '%')")
    List<String> selectRawRecordNosByPrefix(@Param("prefix") String prefix);

    /**
     * 条件批量交接在用病历主管医生（仅当主键、原医生、未删除且非 ANALYZING 匹配时生效）。
     *
     * @param ids          锁定后的病历 ID 集合
     * @param sourceUserId 原主管医生 ID
     * @param targetUserId 目标医生 ID
     * @return 实际更新行数
     */
    @Update({
            "<script>",
            "UPDATE medical_record SET doctor_id = #{targetUserId}, updated_at = NOW()",
            "WHERE doctor_id = #{sourceUserId} AND deleted = 0 AND status &lt;&gt; 'ANALYZING' AND id IN",
            "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>",
            "</script>"
    })
    int transferActiveOwner(@Param("ids") Collection<Long> ids,
                            @Param("sourceUserId") Long sourceUserId,
                            @Param("targetUserId") Long targetUserId);
}
