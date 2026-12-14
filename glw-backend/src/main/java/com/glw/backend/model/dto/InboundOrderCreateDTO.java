package com.glw.backend.model.dto;

import com.glw.backend.model.enums.InboundType;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import lombok.Data;

import java.util.List;

@Data
public class InboundOrderCreateDTO {
    /** 入库类型；缺省为采购入库。 */
    private InboundType inboundType;

    /** 样品入库的供应商；采购入库由采购订单带出，不填。 */
    private Long supplierId;

    /** 采购入库关联的采购订单；样品入库不填。 */
    @Size(max = 100)
    private List<@NotNull Long> purchaseOrderIds;

    private String inboundTime;

    /** 幂等键；同一 key 的重复提交返回原入库单。 */
    @Size(max = 64)
    private String requestKey;

    /** 采购行分配明细；服务端按产品汇总生成入库产品行。 */
    @Valid
    @Size(max = 1000)
    private List<InboundOrderAllocationCreateDTO> allocations;

    /** 样品入库明细；按产品汇总生成入库产品行，每个批次生成零成本库存。 */
    @Valid
    @Size(max = 1000)
    private List<InboundOrderSampleItemCreateDTO> items;
}
