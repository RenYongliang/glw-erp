package com.glw.backend.model.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import lombok.Data;

/** 样品入库明细：产品与批次由用户手填，不关联采购单。 */
@Data
public class InboundOrderSampleItemCreateDTO {
    @NotNull
    private Long productId;

    @NotNull
    @Min(1)
    @Max(100000000)
    private Integer quantity;

    /** 原厂日期码，选填。 */
    @Size(max = 32)
    private String dateCode;

    /** 原厂批次号，选填。 */
    @Size(max = 64)
    private String lotCode;
}
