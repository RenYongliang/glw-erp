package com.glw.backend.model.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 修改产品主数据；供应商供货关系不在此处调整。 */
@Data
public class ProductUpdateDTO {
    @NotNull private Long brandId;
    @NotBlank @Size(max = 64) private String partNo;
    @Size(max = 64) private String packageType;
    @Size(max = 500) private String description;
    @Positive private Integer mpq;
    @NotNull @PositiveOrZero private Integer version;
}
