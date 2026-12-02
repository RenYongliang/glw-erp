package com.glw.backend.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.glw.backend.common.BusinessException;
import com.glw.backend.common.ErrorCode;
import com.glw.backend.mapper.BrandMapper;
import com.glw.backend.mapper.ProductMapper;
import com.glw.backend.model.dto.ProductSaveDTO;
import com.glw.backend.model.dto.ProductUpdateDTO;
import com.glw.backend.model.entity.Brand;
import com.glw.backend.model.entity.Product;
import lombok.AllArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 产品主数据维护。
 *
 * <p>产品只描述品牌、型号、封装，不保存供应商；供应商供货关系在
 * {@code supplier_product} 中维护。
 */
@Service
@Profile("!mock")
@AllArgsConstructor
public class ProductManagementService {
    private final ProductMapper products;
    private final BrandMapper brands;

    @Transactional
    public Long create(ProductSaveDTO input) {
        Brand brand = requireBrand(input.getBrandId());
        String partNo = input.getPartNo().trim();
        String packageType = blankToEmpty(input.getPackageType());
        if (products.selectCount(new LambdaQueryWrapper<Product>()
                .eq(Product::getBrandId, brand.getId())
                .eq(Product::getPartNo, partNo)
                .eq(Product::getPackageType, packageType)) > 0)
            throw new BusinessException(ErrorCode.CONFLICT, "相同品牌、型号和封装的产品已存在");
        Product product = new Product();
        product.setBrandId(brand.getId());
        // product.brand 是展示冗余字段，按品牌主数据回填，品牌改名时由品牌服务同步。
        product.setBrand(brand.getName());
        product.setPartNo(partNo);
        product.setPackageType(packageType);
        product.setDescription(blankToNull(input.getDescription()));
        product.setMpq(input.getMpq());
        product.setVersion(0);
        products.insert(product);
        return product.getId();
    }

    /** 修改产品主数据；供应商供货关系保持不变。 */
    @Transactional
    public Long update(Long id, ProductUpdateDTO input) {
        Product existing = products.selectById(id);
        if (existing == null) throw new BusinessException(ErrorCode.NOT_FOUND, "产品不存在");
        if (!input.getVersion().equals(existing.getVersion()))
            throw new BusinessException(ErrorCode.CONFLICT, "产品已被修改，请刷新后重试");
        Brand brand = requireBrand(input.getBrandId());
        String partNo = input.getPartNo().trim();
        String packageType = blankToEmpty(input.getPackageType());
        if (products.selectCount(new LambdaQueryWrapper<Product>()
                .eq(Product::getBrandId, brand.getId())
                .eq(Product::getPartNo, partNo)
                .eq(Product::getPackageType, packageType)
                .ne(Product::getId, id)) > 0)
            throw new BusinessException(ErrorCode.CONFLICT, "相同品牌、型号和封装的产品已存在");
        int changed = products.update(null, new LambdaUpdateWrapper<Product>()
                .eq(Product::getId, id)
                .eq(Product::getVersion, input.getVersion())
                .set(Product::getBrandId, brand.getId())
                .set(Product::getBrand, brand.getName())
                .set(Product::getPartNo, partNo)
                .set(Product::getPackageType, packageType)
                .set(Product::getDescription, blankToNull(input.getDescription()))
                .set(Product::getMpq, input.getMpq())
                .set(Product::getVersion, input.getVersion() + 1));
        if (changed != 1)
            throw new BusinessException(ErrorCode.CONFLICT, "产品已被修改，请刷新后重试");
        return id;
    }

    private Brand requireBrand(Long brandId) {
        Brand brand = brands.selectById(brandId);
        if (brand == null) throw new BusinessException(ErrorCode.NOT_FOUND, "品牌不存在");
        if (!Boolean.TRUE.equals(brand.getEnabled()))
            throw new BusinessException(ErrorCode.BAD_REQUEST, "品牌已停用");
        return brand;
    }

    /** 封装列用空字符串代替 NULL，避免 MySQL 唯一索引对 NULL 不生效。 */
    private static String blankToEmpty(String value) {
        if (value == null) return "";
        return value.trim();
    }

    private static String blankToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
