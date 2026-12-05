package com.chrishsu.taiwanDivineCha.repository;

import com.chrishsu.taiwanDivineCha.constant.ProductCategory;
import com.chrishsu.taiwanDivineCha.model.Product;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * 商品主鍵是字串 slug (例如 sanxia-biluochun)。前台只查上架 (active) 的商品；後台用 Specification 篩選全部。
 * 售價與庫存在規格上：見 ProductVariantRepository。
 */
@Repository
public interface ProductRepository extends JpaRepository<Product, String>, JpaSpecificationExecutor<Product> {

    /** 前台列表：上架商品，依建立順序 (與原本前端假資料的排列相同)。 */
    @EntityGraph(attributePaths = "variants")
    List<Product> findByActiveTrueOrderByCreatedDateAscIdAsc();

    @EntityGraph(attributePaths = "variants")
    List<Product> findByActiveTrueAndCategoryOrderByCreatedDateAscIdAsc(ProductCategory category);

    Optional<Product> findByIdAndActiveTrue(String id);
}
