package com.glw.backend.model.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;

import lombok.Data;

import java.time.LocalDateTime;

/** 供应商商品供货关系（supplier_product）：同一产品可由多个供应商供货。 */
@Data
@TableName(value = "supplier_product", resultMap = "com.glw.backend.mapper.SupplierProductMapper.BaseResultMap")
public class SupplierProduct {
    /** 主键ID。 */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 供应商id。 */
    @TableField("supplier_id")
    private Long supplierId;

    /** 产品id。 */
    @TableField("product_id")
    private Long productId;

    /** 供应商料号。 */
    @TableField("supplier_part_no")
    private String supplierPartNo;

    /** 是否主供应商。 */
    @TableField("is_primary")
    private Boolean isPrimary;

    /** 乐观锁版本号。 */
    @Version
    @TableField("version")
    private Integer version;

    /** 创建时间。 */
    @TableField(
            value = "created_at",
            insertStrategy = FieldStrategy.NEVER,
            updateStrategy = FieldStrategy.NEVER)
    private LocalDateTime createdAt;

    /** 更新时间。 */
    @TableField(
            value = "updated_at",
            insertStrategy = FieldStrategy.NEVER,
            updateStrategy = FieldStrategy.NEVER)
    private LocalDateTime updatedAt;

    /** 创建人。 */
    @TableField(value = "created_by", fill = FieldFill.INSERT)
    private Long createdBy;

    /** 更新人。 */
    @TableField(value = "updated_by", fill = FieldFill.INSERT_UPDATE)
    private Long updatedBy;
}
