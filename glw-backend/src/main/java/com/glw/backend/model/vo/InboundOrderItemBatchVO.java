package com.glw.backend.model.vo;

import lombok.Data;

import java.math.BigDecimal;

/** 入库明细对应的库存批次，样品入库没有采购分配时用于展示产品批次。 */
@Data
public class InboundOrderItemBatchVO {
    private Long id;
    private String dateCode;
    private String lotCode;
    private Integer quantity;
    private BigDecimal unitCost;
}
