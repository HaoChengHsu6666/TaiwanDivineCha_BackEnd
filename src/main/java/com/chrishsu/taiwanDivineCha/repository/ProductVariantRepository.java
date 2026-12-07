package com.chrishsu.taiwanDivineCha.repository;

import com.chrishsu.taiwanDivineCha.model.ProductVariant;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 商品規格。庫存的增減一律用這裡的條件式 UPDATE (由 InventoryService 呼叫並記帳)：
 * 判斷與增減在同一條 SQL 完成，同時下單也不會超賣，也不會覆蓋別人剛扣掉的庫存。
 * 這些 UPDATE 不遞增 version，所以不會讓後台正在編輯同一規格的表單失效。
 */
@Repository
public interface ProductVariantRepository extends JpaRepository<ProductVariant, Long> {

    @EntityGraph(attributePaths = "product")
    Optional<ProductVariant> findWithProductById(Long id);

    /** 訪客購物車預覽 / 合併：一次載入多個規格 (含商品)。 */
    @EntityGraph(attributePaths = "product")
    List<ProductVariant> findWithProductByIdIn(java.util.Collection<Long> ids);

    List<ProductVariant> findByProductIdOrderBySortOrderAscIdAsc(String productId);

    boolean existsBySku(String sku);

    /** 低庫存 (stock <= 門檻) 的上架規格，庫存少的在前。 */
    @EntityGraph(attributePaths = "product")
    @Query("select v from ProductVariant v where v.active = true and v.product.active = true and v.stock <= v.lowStockThreshold "
            + "order by v.stock asc, v.product.id asc, v.sortOrder asc")
    List<ProductVariant> findLowStock();

    /**
     * 下單扣庫存：只有庫存足夠 (stock >= quantity) 時才扣，回傳 1；不足則不更新、回傳 0。
     * 資料庫另有 CHECK (stock >= 0) 作為最後防線。
     */
    @Modifying
    @Query("update ProductVariant v set v.stock = v.stock - :quantity, v.lastModifiedDate = :now "
            + "where v.id = :id and v.stock >= :quantity")
    int decreaseStock(@Param("id") Long id, @Param("quantity") int quantity, @Param("now") LocalDateTime now);

    /** 取消訂單時回補庫存。規格不存在時回傳 0 (由呼叫端記錄)。 */
    @Modifying
    @Query("update ProductVariant v set v.stock = v.stock + :quantity, v.lastModifiedDate = :now where v.id = :id")
    int increaseStock(@Param("id") Long id, @Param("quantity") int quantity, @Param("now") LocalDateTime now);

    /** 後台調整 (入庫為正、盤損為負)；調整後會小於 0 時不更新、回傳 0。 */
    @Modifying
    @Query("update ProductVariant v set v.stock = v.stock + :delta, v.lastModifiedDate = :now "
            + "where v.id = :id and v.stock + :delta >= 0")
    int adjustStock(@Param("id") Long id, @Param("delta") int delta, @Param("now") LocalDateTime now);

    /**
     * 直接從資料庫讀目前庫存 (不經過持久化內容裡可能過時的實體)。
     * 在剛 UPDATE 過這一列的交易內讀，看到的就是這次異動後的值 (該列在交易結束前被我們鎖著)。
     */
    @Query("select v.stock from ProductVariant v where v.id = :id")
    Optional<Integer> currentStock(@Param("id") Long id);
}
