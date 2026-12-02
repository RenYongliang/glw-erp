package com.glw.backend.model.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 新增产品主数据。供应商供货关系在供应商商品中维护。 */
@Data
public class ProductSaveDTO {
    @NotNull private Long brandId;
    @NotBlank @Size(max = 64) private String partNo;
    @Size(max = 64) private String packageType;
    @Size(max = 500) private String description;
    /** 默认最小包装数量（按基本单位）；不填表示未知。 */
    @Positive private Integer mpq;
}
