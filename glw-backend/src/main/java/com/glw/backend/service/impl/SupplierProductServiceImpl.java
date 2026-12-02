package com.glw.backend.service.impl;

import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.glw.backend.mapper.SupplierProductMapper;
import com.glw.backend.model.entity.SupplierProduct;
import com.glw.backend.service.SupplierProductService;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

/** 供应商商品供货关系基础服务实现。 */
@Service
@Profile("!mock")
public class SupplierProductServiceImpl
        extends ServiceImpl<SupplierProductMapper, SupplierProduct>
        implements SupplierProductService {}
