package com.chrishsu.taiwanDivineCha.repository;

import com.chrishsu.taiwanDivineCha.constant.ProductCategory;
import com.chrishsu.taiwanDivineCha.model.Product;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/** 商品主鍵是字串 slug (例如 sanxia-biluochun)。前台只查上架 (active) 的商品；後台用 Specification 篩選全部。 */
@Repository
public interface ProductRepository extends JpaRepository<Product, String>, JpaSpecificationExecutor<Product> {

    /** 前台列表：上架商品，依建立順序 (與原本前端假資料的排列相同)。 */
    List<Product> findByActiveTrueOrderByCreatedDateAscIdAsc();

    List<Product> findByActiveTrueAndCategoryOrderByCreatedDateAscIdAsc(ProductCategory category);

    Optional<Product> findByIdAndActiveTrue(String id);

    /**
     * 下單扣庫存：只有庫存足夠 (stock >= quantity) 時才扣，回傳 1；不足則不更新、回傳 0。
     * 判斷與扣減在同一條 UPDATE 完成，同時下單也不會超賣。
     */
    @Modifying
    @Query("update Product p set p.stock = p.stock - :quantity, p.lastModifiedDate = :now "
            + "where p.id = :id and p.stock >= :quantity")
    int decreaseStock(@Param("id") String id, @Param("quantity") int quantity, @Param("now") LocalDateTime now);

    /** 取消訂單時回補庫存。商品已不存在時回傳 0 (由呼叫端記錄)。 */
    @Modifying
    @Query("update Product p set p.stock = p.stock + :quantity, p.lastModifiedDate = :now where p.id = :id")
    int increaseStock(@Param("id") String id, @Param("quantity") int quantity, @Param("now") LocalDateTime now);

    /**
     * 後台調整庫存 (入庫為正、盤損為負)：以增減量原子更新，不會覆蓋同時發生的下單扣庫存；
     * 調整後會小於 0 時不更新、回傳 0。
     */
    @Modifying
    @Query("update Product p set p.stock = p.stock + :delta, p.lastModifiedDate = :now "
            + "where p.id = :id and p.stock + :delta >= 0")
    int adjustStock(@Param("id") String id, @Param("delta") int delta, @Param("now") LocalDateTime now);
}
