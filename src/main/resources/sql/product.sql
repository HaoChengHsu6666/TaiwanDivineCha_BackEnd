-- 商品資料表 (參考 DDL + 初始商品資料)。不會自動執行：資料表由 JPA 實體 model/Product.java 透過 ddl-auto=update 建立。
-- 新環境：先啟動一次後端讓 Hibernate 建表，再執行本檔匯入初始商品：
--   docker exec -i mysql_chrishsu mysql -uroot -p --default-character-set=utf8mb4 taiwan_divine_cha < src/main/resources/sql/product.sql
-- 使用 INSERT IGNORE：已存在的商品 (相同 id) 不會被覆蓋，可安全重複執行；之後的商品維護請用後台「商品管理」。
-- price 為一斤 (600g) 的價格；stock 為件數 (不分重量規格)。detail_images / features 為 JSON 陣列字串。

CREATE TABLE IF NOT EXISTS `products` (
  `id` varchar(255) NOT NULL,                       -- 商品代碼 (slug)，購物車與訂單明細以此參照
  `name` varchar(255) NOT NULL,
  `category` varchar(255) NOT NULL,                 -- GREEN_TEA / CHIN_TEA / OOLONG_TEA / BLACK_TEA
  `image_url` varchar(255) NOT NULL,
  `detail_images` text,
  `description` text,
  `price` int NOT NULL,
  `stock` int NOT NULL,
  `weight` varchar(255) DEFAULT NULL,               -- 包裝規格說明 (僅供顯示)
  `features` text,
  `origin` varchar(255) DEFAULT NULL,
  `active` bit(1) NOT NULL DEFAULT b'1',            -- 上架 (1) / 下架 (0)
  `created_date` datetime(6) NOT NULL,
  `last_modified_date` datetime(6) NOT NULL,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 建立時間依序遞增，讓前台維持原本的排列順序
INSERT IGNORE INTO `products`
  (`id`, `name`, `category`, `image_url`, `detail_images`, `description`, `price`, `stock`, `weight`, `features`, `origin`, `active`, `created_date`, `last_modified_date`)
VALUES
  ('sanxia-biluochun', '三峽碧螺春綠', 'GREEN_TEA', 'assets/products/sanxia-biluochun.jpg', '[]', '這是一款來自三峽的頂級碧螺春綠茶，茶葉鮮嫩，香氣清雅，口感甘醇。', 800, 100, '150g', '["手工採摘", "清香甘醇", "高山綠茶"]', '台灣三峽', b'1', '2025-01-01 00:00:00', '2025-01-01 00:00:00'),
  ('shanlinxi-qing', '杉林溪青', 'CHIN_TEA', 'assets/products/shanlinxi-qing.jpg', '[]', '杉林溪高山烏龍茶，茶湯金黃明亮，帶有獨特的花果香，喉韻悠長。', 1200, 100, '150g', '["高山烏龍", "花果香", "喉韻悠長"]', '台灣杉林溪', b'1', '2025-01-01 00:00:01', '2025-01-01 00:00:01'),
  ('dongding-oolong', '凍頂烏龍', 'OOLONG_TEA', 'assets/products/dongding-oolong.jpg', '[]', '經典凍頂烏龍，茶葉緊實，發酵程度適中，香氣濃郁，口感醇厚回甘。', 950, 100, '150g', '["傳統工藝", "濃郁醇厚", "回甘"]', '台灣鹿谷', b'1', '2025-01-01 00:00:02', '2025-01-01 00:00:02'),
  ('beipu-oriental-beauty', '北埔東方美人', 'BLACK_TEA', 'assets/products/beipu-oriental-beauty.jpg', '[]', '獨具蜜香和熟果香的東方美人茶，茶湯橙紅，滋味醇厚甘潤。', 1500, 100, '75g', '["小綠葉蟬", "蜜香", "熟果香"]', '台灣北埔', b'1', '2025-01-01 00:00:03', '2025-01-01 00:00:03'),
  ('sun-moon-lake-ruby', '日月潭紅玉', 'BLACK_TEA', 'assets/products/sun-moon-lake-ruby.jpg', '[]', '台灣特有紅茶品種，帶有天然肉桂和薄荷香氣，茶湯紅艷，口感溫潤。', 700, 100, '100g', '["台茶18號", "肉桂薄荷香", "溫潤"]', '台灣日月潭', b'1', '2025-01-01 00:00:04', '2025-01-01 00:00:04'),
  ('Mucha_Tieguanyin', '木柵鐵觀音', 'OOLONG_TEA', 'assets/products/Mucha_Tieguanyin.jpg', '[]', '傳統木柵鐵觀音，經過重發酵和足夠的烘焙，茶湯醇厚，帶有獨特的火香和觀音韻。', 1000, 100, '150g', '["傳統工藝", "濃郁焙火香", "觀音韻"]', '台灣木柵', b'1', '2025-01-01 00:00:05', '2025-01-01 00:00:05'),
  ('Alishan_Jinxuan_Tea', '阿里山金萱', 'CHIN_TEA', 'assets/products/Alishan_Jinxuan_Tea.jpg', '[]', '來自阿里山高海拔的金萱茶，茶湯清澈，帶有獨特的奶香味和淡淡的花香，口感滑潤甘甜。', 900, 100, '150g', '["高山金萱", "天然奶香", "清甜滑潤"]', '台灣阿里山', b'1', '2025-01-01 00:00:06', '2025-01-01 00:00:06'),
  ('Lishan_Green_Tea', '梨山烏龍綠', 'GREEN_TEA', 'assets/products/Lishan_Green_Tea.jpg', '[]', '梨山烏龍綠，結合了綠茶的鮮爽和烏龍茶的醇厚，口感清雅回甘，帶有高山獨有的冷礦味。', 1300, 100, '150g', '["高山茶", "清雅回甘", "冷礦味"]', '台灣梨山', b'1', '2025-01-01 00:00:07', '2025-01-01 00:00:07');
