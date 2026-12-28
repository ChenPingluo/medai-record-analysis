package com.medai.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.medai.dto.admin.vo.DeletedPatientVO;
import com.medai.entity.PatientInfo;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.Collection;
import java.util.List;

/**
 * PatientInfo 数据访问 Mapper（含绕过逻辑删除的回收站原生 SQL 与交接/删除行锁 SQL）。
 */
@Mapper
public interface PatientInfoMapper extends BaseMapper<PatientInfo> {

    /**
     * 按主键加行级排他锁查询未删除患者。
     *
     * @param id 患者 ID
     * @return 加锁后的在用患者实体，不存在或已删除返回 null
     */
    @Select("SELECT * FROM patient_info WHERE id = #{id} AND deleted = 0 FOR UPDATE")
    PatientInfo selectByIdForUpdate(@Param("id") Long id);

    /**
     * 绕过逻辑删除查询患者原始行（含 deleted = 1）。
     *
     * @param id 患者 ID
     * @return 患者实体，不存在返回 null
     */
    @Select("SELECT * FROM patient_info WHERE id = #{id}")
    PatientInfo selectRawById(@Param("id") Long id);

    /**
     * 绕过逻辑删除并加行级排他锁查询患者原始行（用于回收站恢复及归属校验）。
     *
     * @param id 患者 ID
     * @return 加锁后的患者实体，不存在返回 null
     */
    @Select("SELECT * FROM patient_info WHERE id = #{id} FOR UPDATE")
    PatientInfo selectRawByIdForUpdate(@Param("id") Long id);

    /**
     * 绕过逻辑删除按主键升序批量锁定患者原始行。
     *
     * @param ids 患者 ID 集合（须非空）
     * @return 按 id 升序排列的患者实体列表
     */
    @Select({
            "<script>",
            "SELECT * FROM patient_info WHERE id IN",
            "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>",
            "ORDER BY id ASC FOR UPDATE",
            "</script>"
    })
    List<PatientInfo> selectRawByIdsForUpdate(@Param("ids") Collection<Long> ids);

    /**
     * 按归属医生查询全部未删除患者（主键升序加排他锁，供交接锁定使用）。
     *
     * @param creatorId 归属医生 ID
     * @return 加锁后的在用患者列表
     */
    @Select("SELECT * FROM patient_info WHERE creator_id = #{creatorId} AND deleted = 0 ORDER BY id ASC FOR UPDATE")
    List<PatientInfo> selectActiveByCreatorIdForUpdate(@Param("creatorId") Long creatorId);

    /**
     * 查询某归属医生名下在用患者 ID（预读定位用，无锁）。
     *
     * @param creatorId 归属医生 ID
     * @return 在用患者 ID 列表
     */
    @Select("SELECT id FROM patient_info WHERE creator_id = #{creatorId} AND deleted = 0 ORDER BY id ASC")
    List<Long> selectActiveIdsByCreatorId(@Param("creatorId") Long creatorId);

    /**
     * 统计某归属医生名下在用患者数。
     *
     * @param creatorId 归属医生 ID
     * @return 在用患者数
     */
    @Select("SELECT COUNT(*) FROM patient_info WHERE creator_id = #{creatorId} AND deleted = 0")
    long countActiveByCreatorId(@Param("creatorId") Long creatorId);

    /**
     * 统计某归属医生名下已逻辑删除患者数（绕过 @TableLogic）。
     *
     * @param creatorId 归属医生 ID
     * @return 已删患者数
     */
    @Select("SELECT COUNT(*) FROM patient_info WHERE creator_id = #{creatorId} AND deleted = 1")
    long countDeletedByCreatorId(@Param("creatorId") Long creatorId);

    /**
     * 分页查询已逻辑删除患者（绕过 @TableLogic），附带归属医生姓名与名下已删病历数。
     *
     * @param keyword 模糊关键字（匹配 patient_no / name / phone）
     * @param offset  偏移量
     * @param limit   条数上限
     * @return 已删患者 VO 列表（phone/idCard 仍为原值，由 Service 层脱敏）
     */
    @Select({
            "<script>",
            "SELECT p.id, p.patient_no, p.name, p.gender, p.age, p.phone, p.id_card,",
            "       p.creator_id, u.real_name AS creator_name,",
            "       (SELECT COUNT(*) FROM medical_record mr WHERE mr.patient_id = p.id AND mr.deleted = 1) AS deleted_record_count,",
            "       p.updated_at AS deleted_at",
            "FROM patient_info p",
            "LEFT JOIN sys_user u ON u.id = p.creator_id",
            "WHERE p.deleted = 1",
            "<if test='keyword != null and keyword != \"\"'>",
            "  AND (p.patient_no LIKE CONCAT('%', #{keyword}, '%')",
            "       OR p.name LIKE CONCAT('%', #{keyword}, '%')",
            "       OR p.phone LIKE CONCAT('%', #{keyword}, '%'))",
            "</if>",
            "ORDER BY p.updated_at DESC, p.id DESC",
            "LIMIT #{offset}, #{limit}",
            "</script>"
    })
    List<DeletedPatientVO> selectDeletedList(@Param("keyword") String keyword,
                                             @Param("offset") long offset,
                                             @Param("limit") long limit);

    /**
     * 统计已逻辑删除患者总数（绕过 @TableLogic）。
     *
     * @param keyword 模糊关键字
     * @return 总条数
     */
    @Select({
            "<script>",
            "SELECT COUNT(*) FROM patient_info p",
            "WHERE p.deleted = 1",
            "<if test='keyword != null and keyword != \"\"'>",
            "  AND (p.patient_no LIKE CONCAT('%', #{keyword}, '%')",
            "       OR p.name LIKE CONCAT('%', #{keyword}, '%')",
            "       OR p.phone LIKE CONCAT('%', #{keyword}, '%'))",
            "</if>",
            "</script>"
    })
    long countDeleted(@Param("keyword") String keyword);

    /**
     * 条件恢复已逻辑删除患者（仅当 deleted = 1 时生效）。
     *
     * @param id 患者 ID
     * @return 受影响行数（正常应恰好为 1）
     */
    @Update("UPDATE patient_info SET deleted = 0, updated_at = NOW() WHERE id = #{id} AND deleted = 1")
    int restoreById(@Param("id") Long id);

    /**
     * 条件恢复已逻辑删除患者并同步变更为指定启用医生（原归属账号已变更为非医生角色时使用）。
     *
     * @param id           患者 ID
     * @param oldCreatorId 原归属账号 ID
     * @param newCreatorId 接管医生 ID
     * @return 受影响行数（正常应恰好为 1）
     */
    @Update("UPDATE patient_info SET deleted = 0, creator_id = #{newCreatorId}, updated_at = NOW() "
            + "WHERE id = #{id} AND deleted = 1 AND creator_id = #{oldCreatorId}")
    int restoreByIdWithOwner(@Param("id") Long id,
                             @Param("oldCreatorId") Long oldCreatorId,
                             @Param("newCreatorId") Long newCreatorId);

    /**
     * 按前缀查询全部患者编号（绕过 @TableLogic 逻辑删除过滤，防止新建编号撞 uk_patient_no 唯一索引）。
     *
     * @param prefix 编号前缀（如 PT20261227）
     * @return 含已删除行的全部匹配编号
     */
    @Select("SELECT patient_no FROM patient_info WHERE patient_no LIKE CONCAT(#{prefix}, '%')")
    List<String> selectRawPatientNosByPrefix(@Param("prefix") String prefix);

    /**
     * 条件批量交接在用患者归属（仅当主键匹配、原归属匹配且 deleted = 0 时更新）。
     *
     * @param ids          锁定后的患者 ID 集合
     * @param sourceUserId 原归属医生 ID
     * @param targetUserId 目标医生 ID
     * @return 实际更新行数
     */
    @Update({
            "<script>",
            "UPDATE patient_info SET creator_id = #{targetUserId}, updated_at = NOW()",
            "WHERE creator_id = #{sourceUserId} AND deleted = 0 AND id IN",
            "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>",
            "</script>"
    })
    int transferActiveOwner(@Param("ids") Collection<Long> ids,
                            @Param("sourceUserId") Long sourceUserId,
                            @Param("targetUserId") Long targetUserId);
}
