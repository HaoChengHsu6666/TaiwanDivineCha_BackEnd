package com.chrishsu.taiwanDivineCha.model;

import com.chrishsu.taiwanDivineCha.constant.ProductCategory;
import com.chrishsu.taiwanDivineCha.converter.StringListConverter; // 引入自定義轉換器

import jakarta.persistence.*; // 使用 jakarta.persistence.*
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime; // 推薦使用 java.time.* 而不是 java.util.Date
import java.util.ArrayList;
import java.util.List; // 用於 detailImages 和 features

@Data
@Entity
@Table(name = "products")
@jakarta.persistence.EntityListeners(com.chrishsu.taiwanDivineCha.cache.CacheInvalidatingEntityListener.class) // 寫入後清除快取 // 確保表名為 products
public class Product {

  @Id // 設定為主鍵
  @Column(name = "id", nullable = false, unique = true, length = 255) // 例如 'sanxia-biluochun'
  private String id; // 與前端的 id: string 保持一致，作為主鍵

  @Column(name = "name", nullable = false) // 商品名稱
  private String name; // 將 ProductName 修改為 name

  @Enumerated(EnumType.STRING) // 將 Enum 存儲為字符串
  @JdbcTypeCode(SqlTypes.VARCHAR) // 新建資料表時用 VARCHAR 而非 MySQL ENUM (既有資料表欄位不會被 ddl-auto 修改)
  @Column(name = "category", nullable = false)
  private ProductCategory category; // 茶品分類

  @Column(name = "image_url", nullable = false) // 商品主要圖片路徑
  private String imageUrl;

  @Convert(converter = StringListConverter.class) // 使用轉換器處理 List<String> 到 String (JSON)
  @Column(name = "detail_images", columnDefinition = "TEXT") // 細節圖片路徑陣列，存儲為 TEXT
  private List<String> detailImages;

  @Column(name = "description", columnDefinition = "TEXT") // 詳細描述，存儲為 TEXT
  private String description;

  @Convert(converter = StringListConverter.class) // 使用轉換器處理 List<String> 到 String (JSON)
  @Column(name = "features", columnDefinition = "TEXT") // 特點 (可選，允許為 NULL)，存儲為 TEXT
  private List<String> features;

  @Column(name = "origin") // 產地 (可選，允許為 NULL)
  private String origin;

  /** 茶品屬性：焙火、發酵、咖啡因、風味標籤 (V5)。沒有資料時為 null。 */
  @Embedded
  private TeaProfile teaProfile;

  /** 熱泡建議 (V5)。沒有資料時為 null。 */
  @Embedded
  private HotBrewGuide hotBrew;

  /** 冷泡建議 (V5)。沒有資料時為 null。 */
  @Embedded
  private ColdBrewGuide coldBrew;

  /**
   * 是否上架。下架 (false) 的商品不會出現在前台、不能加入購物車或結帳，但保留資料
   * (購物車項目以外鍵參照商品，不能直接刪除；歷史訂單則有自己的快照)。
   * 資料庫預設 true：ddl-auto 對既有資料新增此欄位時，原有商品維持上架。
   */
  @ColumnDefault("true")
  @Column(name = "active", nullable = false)
  private Boolean active = true;

  /**
   * 規格 (SKU)：售價與庫存都在規格上 (V2 之前的 price / stock / weight 欄位已移除)。
   * 依 sortOrder、id 排序；新增商品時隨商品一起寫入。商品主鍵是預先指定的字串，
   * Spring Data 的 save 對它會走 merge 而不是 persist，所以兩種 cascade 都要。
   */
  @OneToMany(mappedBy = "product", cascade = {CascadeType.PERSIST, CascadeType.MERGE})
  @OrderBy("sortOrder ASC, id ASC")
  @ToString.Exclude
  @EqualsAndHashCode.Exclude
  private List<ProductVariant> variants = new ArrayList<>();

  /** 加入規格並設定雙向關聯。 */
  public void addVariant(ProductVariant variant) {
    variant.setProduct(this);
    variants.add(variant);
  }

  @Column(name = "created_date", nullable = false, updatable = false)
  private LocalDateTime createdDate; // 創建日期 (使用 LocalDateTime)

  @Column(name = "last_modified_date", nullable = false)
  private LocalDateTime lastModifiedDate; // 最後修改日期 (使用 LocalDateTime)

  // 在實體生命週期事件中自動設定日期
  // createdDate 通常不提供 setter，因為它在創建時自動設定
  @PrePersist
  protected void onCreate() {
    // 預設商品 (ProductSeeder) 會帶固定的建立時間以維持排列順序；其他情況為現在時間
    if (this.createdDate == null) {
      this.createdDate = LocalDateTime.now();
    }
    this.lastModifiedDate = LocalDateTime.now();
  }

  // lastModifiedDate 通常不提供 setter，因為它在更新時自動設定
  @PreUpdate
  protected void onUpdate() {
    this.lastModifiedDate = LocalDateTime.now();
  }

  // Constructor (可以根據需要添加，或使用 Lombok 自動生成)
  public Product() {}

}
