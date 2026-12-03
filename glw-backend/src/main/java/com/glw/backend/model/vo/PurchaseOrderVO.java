package com.glw.backend.model.vo;

import com.glw.backend.model.enums.PurchaseOrderStatus;
import com.glw.backend.model.enums.PurchasePaymentStatus;
import com.glw.backend.model.enums.PurchaseReceiptStatus;
import com.glw.backend.model.enums.TaxIncluded;

import lombok.Data;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Data
public class PurchaseOrderVO {
    private Long id;
    private String purchaseOrderNo;
    private String orderTime;
    private Long supplierId;
    private String supplierName;
    private String supplierShortName;
    /** 供应商联系方式，采购合同使用。 */
    private String supplierContact;
    private String supplierPhone;
    private String supplierAddress;
    /** 供应商付款条件，采购合同展示。 */
    private String supplierPaymentTerms;
    private String deliveryTime;
    private String warehouseCode;
    private String warehouseName;

    /** 单价口径, EXCLUDED:未税; INCLUDED:含税；整张订单统一。 */
    private TaxIncluded taxIncluded;

    private PurchaseOrderStatus orderStatus;
    private PurchaseReceiptStatus receiptStatus;
    private PurchasePaymentStatus paymentStatus;
    /** 已登记但尚未核销的预付款余额。 */
    private BigDecimal prepaymentAmount;
    private String remark;
    private Integer version;
    private List<PurchaseOrderItemVO> items = new ArrayList<>();
}
