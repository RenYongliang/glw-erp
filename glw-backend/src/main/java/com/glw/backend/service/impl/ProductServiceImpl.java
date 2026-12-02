package com.glw.backend.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.glw.backend.mapper.ProductMapper;
import com.glw.backend.mapper.SupplierMapper;
import com.glw.backend.mapper.SupplierProductMapper;
import com.glw.backend.model.dto.ProductPageDTO;
import com.glw.backend.model.entity.Product;
import com.glw.backend.model.entity.Supplier;
import com.glw.backend.model.entity.SupplierProduct;
import com.glw.backend.model.vo.ProductCostBatchVO;
import com.glw.backend.model.vo.ProductOptionVO;
import com.glw.backend.service.ProductService;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import lombok.AllArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

/** 产品信息表基础服务实现。 */
@Service
@Profile("!mock")
@AllArgsConstructor
public class ProductServiceImpl extends ServiceImpl<ProductMapper, Product>
        implements ProductService {
    private final SupplierProductMapper supplierProducts;
    private final SupplierMapper suppliers;

    @Override
    public IPage<ProductOptionVO> pageOptions(ProductPageDTO pageDTO) {
        String keyword = pageDTO.getKeyword();
        IPage<ProductOptionVO> page = baseMapper.selectOptions(
                pageDTO.toPage(), keyword == null ? null : keyword.trim());
        fillSuppliers(page.getRecords());
        return page;
    }

    @Override
    public List<ProductCostBatchVO> costBatches(Long productId) {
        return baseMapper.selectCostBatches(productId);
    }

    /** 产品与供应商已解耦，列表的供应商信息按 supplier_product 批量回填。 */
    private void fillSuppliers(List<ProductOptionVO> records) {
        if (records.isEmpty()) return;
        List<Long> productIds = records.stream().map(ProductOptionVO::getId).toList();
        List<SupplierProduct> links = supplierProducts.selectList(
                new LambdaQueryWrapper<SupplierProduct>()
                        .in(SupplierProduct::getProductId, productIds)
                        .orderByAsc(SupplierProduct::getId));
        Set<Long> supplierIds = links.stream().map(SupplierProduct::getSupplierId)
                .collect(Collectors.toSet());
        Map<Long, String> names = supplierIds.isEmpty() ? Map.of()
                : suppliers.selectByIds(supplierIds).stream()
                        .collect(Collectors.toMap(Supplier::getId, Supplier::getName, (a, b) -> a));
        Map<Long, List<SupplierProduct>> byProduct = links.stream()
                .collect(Collectors.groupingBy(SupplierProduct::getProductId));
        for (ProductOptionVO row : records) {
            List<SupplierProduct> productLinks = byProduct.getOrDefault(row.getId(), List.of());
            row.setSupplierIds(productLinks.stream()
                    .map(SupplierProduct::getSupplierId).distinct().toList());
            row.setSupplierNames(productLinks.stream()
                    .map(link -> names.get(link.getSupplierId()))
                    .filter(Objects::nonNull)
                    .distinct()
                    .collect(Collectors.joining("、")));
        }
    }
}
