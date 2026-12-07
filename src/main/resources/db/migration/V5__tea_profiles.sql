-- V5：茶品屬性與沖泡建議 (products 的欄位，全部可為 NULL：沒有資料的商品 (例如禮盒) 整組留空)。
--
-- * roast_level / oxidation_level / caffeine_level：列舉名稱 (constant/RoastLevel、OxidationLevel、CaffeineLevel)
-- * flavor_tags：逗號分隔的列舉名稱 (constant/FlavorTag，例如 'FLORAL,FRUITY')
-- * hot_*：熱泡水溫 (°C)、茶葉公克 / 水量毫升、第 1–3 泡浸泡秒數
-- * cold_*：冷泡茶葉公克 / 水量毫升、冷藏浸泡時數
--
-- 下方 UPDATE 為既有的 8 款預設茶品 (依商品代碼) 補上資料；全新資料庫此時還沒有商品 (UPDATE 不影響任何列)，
-- 之後由 ProductSeeder 從 seed/products.json 寫入同一份資料 (db/FlywayMigrationTest 檢查兩者一致)。
-- 只用 MySQL 8 / TiDB / H2 (MODE=MySQL) 都支援的語法。

ALTER TABLE products ADD COLUMN roast_level VARCHAR(20) NULL;
ALTER TABLE products ADD COLUMN oxidation_level VARCHAR(20) NULL;
ALTER TABLE products ADD COLUMN caffeine_level VARCHAR(20) NULL;
ALTER TABLE products ADD COLUMN flavor_tags VARCHAR(255) NULL;
ALTER TABLE products ADD COLUMN hot_water_temp_c INT NULL;
ALTER TABLE products ADD COLUMN hot_tea_grams INT NULL;
ALTER TABLE products ADD COLUMN hot_water_ml INT NULL;
ALTER TABLE products ADD COLUMN hot_steep1_seconds INT NULL;
ALTER TABLE products ADD COLUMN hot_steep2_seconds INT NULL;
ALTER TABLE products ADD COLUMN hot_steep3_seconds INT NULL;
ALTER TABLE products ADD COLUMN cold_tea_grams INT NULL;
ALTER TABLE products ADD COLUMN cold_water_ml INT NULL;
ALTER TABLE products ADD COLUMN cold_steep_hours INT NULL;

-- 三峽碧螺春：不發酵綠茶，低溫沖泡保留菁香與豆香
UPDATE products SET roast_level = 'NONE', oxidation_level = 'UNFERMENTED', caffeine_level = 'MEDIUM', flavor_tags = 'FRESH_GRASS,NUTTY,FLORAL',
    hot_water_temp_c = 80, hot_tea_grams = 3, hot_water_ml = 150, hot_steep1_seconds = 60, hot_steep2_seconds = 45, hot_steep3_seconds = 75,
    cold_tea_grams = 10, cold_water_ml = 1000, cold_steep_hours = 6
WHERE id = 'sanxia-biluochun';
-- 杉林溪高山青茶：輕發酵清香型，球形茶需高溫讓葉片舒展
UPDATE products SET roast_level = 'NONE', oxidation_level = 'LIGHT', caffeine_level = 'MEDIUM', flavor_tags = 'FLORAL,FRUITY',
    hot_water_temp_c = 95, hot_tea_grams = 5, hot_water_ml = 150, hot_steep1_seconds = 50, hot_steep2_seconds = 30, hot_steep3_seconds = 45,
    cold_tea_grams = 12, cold_water_ml = 1000, cold_steep_hours = 8
WHERE id = 'shanlinxi-qing';
-- 凍頂烏龍：傳統中發酵、中焙火，焙火與熟果香
UPDATE products SET roast_level = 'MEDIUM', oxidation_level = 'MEDIUM', caffeine_level = 'MEDIUM', flavor_tags = 'ROASTED,NUTTY,FRUITY',
    hot_water_temp_c = 95, hot_tea_grams = 5, hot_water_ml = 150, hot_steep1_seconds = 60, hot_steep2_seconds = 40, hot_steep3_seconds = 50,
    cold_tea_grams = 12, cold_water_ml = 1000, cold_steep_hours = 8
WHERE id = 'dongding-oolong';
-- 北埔東方美人：小綠葉蟬著涎、重發酵，嫩芽宜降溫沖泡
UPDATE products SET roast_level = 'NONE', oxidation_level = 'HEAVY', caffeine_level = 'MEDIUM', flavor_tags = 'HONEY,FRUITY,FLORAL',
    hot_water_temp_c = 85, hot_tea_grams = 3, hot_water_ml = 150, hot_steep1_seconds = 50, hot_steep2_seconds = 40, hot_steep3_seconds = 60,
    cold_tea_grams = 10, cold_water_ml = 1000, cold_steep_hours = 6
WHERE id = 'beipu-oriental-beauty';
-- 日月潭紅玉 (台茶18號)：全發酵紅茶，肉桂與薄荷香
UPDATE products SET roast_level = 'NONE', oxidation_level = 'FULL', caffeine_level = 'HIGH', flavor_tags = 'SPICED,HONEY',
    hot_water_temp_c = 90, hot_tea_grams = 3, hot_water_ml = 150, hot_steep1_seconds = 60, hot_steep2_seconds = 45, hot_steep3_seconds = 75,
    cold_tea_grams = 8, cold_water_ml = 1000, cold_steep_hours = 6
WHERE id = 'sun-moon-lake-ruby';
-- 木柵鐵觀音：重發酵、重焙火，沸水沖泡帶出火香與觀音韻
UPDATE products SET roast_level = 'HEAVY', oxidation_level = 'HEAVY', caffeine_level = 'MEDIUM', flavor_tags = 'ROASTED,WOODSY,FRUITY',
    hot_water_temp_c = 100, hot_tea_grams = 5, hot_water_ml = 150, hot_steep1_seconds = 60, hot_steep2_seconds = 45, hot_steep3_seconds = 60,
    cold_tea_grams = 12, cold_water_ml = 1000, cold_steep_hours = 8
WHERE id = 'Mucha_Tieguanyin';
-- 阿里山金萱 (台茶12號)：輕發酵，略降水溫保留奶香
UPDATE products SET roast_level = 'NONE', oxidation_level = 'LIGHT', caffeine_level = 'MEDIUM', flavor_tags = 'CREAMY,FLORAL',
    hot_water_temp_c = 90, hot_tea_grams = 5, hot_water_ml = 150, hot_steep1_seconds = 50, hot_steep2_seconds = 30, hot_steep3_seconds = 45,
    cold_tea_grams = 12, cold_water_ml = 1000, cold_steep_hours = 8
WHERE id = 'Alishan_Jinxuan_Tea';
-- 梨山烏龍綠：青心烏龍品種製成綠茶，不發酵
UPDATE products SET roast_level = 'NONE', oxidation_level = 'UNFERMENTED', caffeine_level = 'MEDIUM', flavor_tags = 'FRESH_GRASS,FLORAL',
    hot_water_temp_c = 85, hot_tea_grams = 3, hot_water_ml = 150, hot_steep1_seconds = 60, hot_steep2_seconds = 45, hot_steep3_seconds = 75,
    cold_tea_grams = 10, cold_water_ml = 1000, cold_steep_hours = 6
WHERE id = 'Lishan_Green_Tea';
