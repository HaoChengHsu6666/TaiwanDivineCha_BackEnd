-- V7：修正預設茶品 Lishan_Green_Tea 的資料。商品照片是球型的梨山高冷烏龍、首頁卡片寫「梨山高山青」，
-- 但名稱「梨山烏龍綠」、分類 (綠茶) 與 V5 的茶品屬性 (不發酵、85°C) 寫的卻是綠茶。
-- 統一為輕發酵、不焙火的高山青茶，與同類的杉林溪、阿里山金萱 (CHIN_TEA、LIGHT) 一致。
--
-- * 商品代碼 Lishan_Green_Tea 不變：它是主鍵，規格、SKU、購物車與訂單明細都引用它。
-- * 每一組欄位只在「仍是原本的種子資料」時才更新，管理員在後台改過的內容不會被覆蓋。
--   description 是 TEXT (H2 為 CLOB)，以 LIKE 比對開頭而不是 =。
-- * 全新資料庫此時還沒有商品 (UPDATE 不影響任何列)，之後由 ProductSeeder 從 seed/products.json 寫入同一份資料
--   (db/FlywayMigrationTest 檢查兩者一致)。
-- * 已執行過的 V5 不可修改：Flyway 會因 checksum 不符而拒絕啟動。
-- 只用 MySQL 8 / TiDB / H2 (MODE=MySQL) 都支援的語法。

UPDATE products SET name = '梨山高山青'
WHERE id = 'Lishan_Green_Tea' AND name = '梨山烏龍綠';

UPDATE products SET category = 'CHIN_TEA'
WHERE id = 'Lishan_Green_Tea' AND category = 'GREEN_TEA';

UPDATE products SET description = '梨山高山青，選用台中梨山高海拔茶區的青心烏龍，輕發酵、不焙火，茶湯蜜綠清澈，花香清雅，入口甘醇回甘，帶有高山茶獨有的冷礦味。'
WHERE id = 'Lishan_Green_Tea' AND description LIKE '梨山烏龍綠，結合了綠茶的鮮爽%';

-- 茶品屬性與沖泡建議：整組仍是 V5 的值才更新 (高山烏龍：95°C、5 g / 150 ml，冷泡 12 g / 1000 ml、8 小時)
UPDATE products SET oxidation_level = 'LIGHT', flavor_tags = 'FLORAL,FRUITY',
    hot_water_temp_c = 95, hot_tea_grams = 5, hot_steep1_seconds = 50, hot_steep2_seconds = 30, hot_steep3_seconds = 45,
    cold_tea_grams = 12, cold_steep_hours = 8
WHERE id = 'Lishan_Green_Tea'
  AND roast_level = 'NONE' AND oxidation_level = 'UNFERMENTED' AND caffeine_level = 'MEDIUM'
  AND flavor_tags = 'FRESH_GRASS,FLORAL'
  AND hot_water_temp_c = 85 AND hot_tea_grams = 3 AND hot_water_ml = 150
  AND hot_steep1_seconds = 60 AND hot_steep2_seconds = 45 AND hot_steep3_seconds = 75
  AND cold_tea_grams = 10 AND cold_water_ml = 1000 AND cold_steep_hours = 6;
