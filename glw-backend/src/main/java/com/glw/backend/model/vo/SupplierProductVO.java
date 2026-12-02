package com.glw.backend.model.vo;

/** 供应商商品列表行，附带产品主数据便于展示。 */
public record SupplierProductVO(Long id, Long supplierId, String supplierName, Long productId,
                                String brand, String partNo, String packageType, String description,
                                Integer mpq, String supplierPartNo, Boolean isPrimary,
                                Integer version) {}
