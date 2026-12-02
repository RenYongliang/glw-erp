package com.glw.backend.controller;

import com.glw.backend.common.ApiResponse;
import com.glw.backend.model.dto.SupplierProductSaveDTO;
import com.glw.backend.model.vo.SupplierProductVO;
import com.glw.backend.service.SupplierManagementService;
import jakarta.validation.Valid;
import lombok.AllArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/supplier-product")
@Profile("!mock")
@AllArgsConstructor
public class SupplierProductController {
    private final SupplierManagementService management;

    @GetMapping("/list")
    public ApiResponse<List<SupplierProductVO>> list(
            @RequestParam(required = false) Long supplierId,
            @RequestParam(required = false) String keyword) {
        return ApiResponse.ok(management.products(supplierId, keyword));
    }

    @PostMapping
    public ApiResponse<SupplierProductVO> create(@Valid @RequestBody SupplierProductSaveDTO input) {
        return ApiResponse.ok(management.saveProduct(input));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id, @RequestParam Integer version) {
        management.deleteProduct(id, version);
        return ApiResponse.ok(null);
    }
}
