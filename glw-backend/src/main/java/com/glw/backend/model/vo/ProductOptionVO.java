package com.glw.backend.model.vo;

import java.math.BigDecimal;
import java.util.List;
import lombok.Data;

@Data
public class ProductOptionVO {
    private Long id;
    private Long brandId;
    private String brand;
    private String partNo;
    private String packageType;
    private String description;
    private Integer mpq;
    private Long stockQuantity;
    private BigDecimal estimatedCost;
    private BigDecimal minCost;
    private BigDecimal maxCost;
    /** 乐观锁版本号，编辑产品时回传。 */
    private Integer version;
    /** 可供货的供应商ID；产品主数据与供应商解耦后由 supplier_product 提供。 */
    private List<Long> supplierIds;
    /** 可供货的供应商名称，列表展示用，多个以顿号分隔。 */
    private String supplierNames;
}
