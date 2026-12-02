package com.glw.backend.model.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 为供应商关联一个产品。 */
@Data
public class SupplierProductSaveDTO {
    @NotNull private Long supplierId;
    @NotNull private Long productId;
    @Size(max = 64) private String supplierPartNo;
}
