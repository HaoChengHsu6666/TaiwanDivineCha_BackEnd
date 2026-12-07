package com.chrishsu.taiwanDivineCha.bootstrap;

import com.chrishsu.taiwanDivineCha.constant.ProductCategory;
import com.chrishsu.taiwanDivineCha.constant.VariantType;
import com.chrishsu.taiwanDivineCha.dto.admin.AdminVariantRequest;
import com.chrishsu.taiwanDivineCha.model.Product;
import com.chrishsu.taiwanDivineCha.model.ProductVariant;
import com.chrishsu.taiwanDivineCha.repository.InventoryMovementRepository;
import com.chrishsu.taiwanDivineCha.repository.ProductRepository;
import com.chrishsu.taiwanDivineCha.repository.ProductVariantRepository;
import com.chrishsu.taiwanDivineCha.support.OrderFixtures;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 啟動時的預設商品寫入。測試設定關閉了自動執行 (app.seed.products.enabled=false)，這裡直接呼叫 seedIfEmpty()。
 */
@SpringBootTest
@AutoConfigureMockMvc
class ProductSeederTest {

    private static final List<String> SEED_IDS = List.of(
            "sanxia-biluochun", "shanlinxi-qing", "dongding-oolong", "beipu-oriental-beauty",
            "sun-moon-lake-ruby", "Mucha_Tieguanyin", "Alishan_Jinxuan_Tea", "Lishan_Green_Tea");
    private static final String CUSTOM_ID = "seeder-test-custom";

    @Autowired private ProductSeeder seeder;
    @Autowired private ProductRepository productRepository;
    @Autowired private ProductVariantRepository variantRepository;
    @Autowired private InventoryMovementRepository movementRepository;
    @Autowired private MockMvc mockMvc;

    @BeforeEach
    @AfterEach
    void cleanUp() {
        List<String> ids = new ArrayList<>(SEED_IDS);
        ids.add(CUSTOM_ID);
        OrderFixtures.deleteProducts(productRepository, variantRepository, movementRepository, ids);
    }

    @Test
    void emptyCatalogGetsTheEightDefaultTeasWithThreeLooseLeafSkus() throws Exception {
        assertThat(productRepository.count()).as("other test classes must clean up their products").isZero();

        assertThat(seeder.seedIfEmpty()).isEqualTo(8);

        assertThat(productRepository.count()).isEqualTo(8);
        Product first = productRepository.findById("sanxia-biluochun").orElseThrow();
        assertThat(first.getName()).isEqualTo("三峽碧螺春綠");
        assertThat(first.getCategory()).isEqualTo(ProductCategory.GREEN_TEA);
        assertThat(first.getActive()).isTrue();
        assertThat(first.getFeatures()).containsExactly("手工採摘", "清香甘醇", "高山綠茶");
        assertThat(first.getDetailImages()).isEmpty();
        assertThat(productRepository.findAll()).allMatch(Product::getActive);

        // 與 V2 migration 對既有商品的轉換相同：600g 原價原庫存、300g ×0.5、150g ×0.25 且庫存 0
        List<ProductVariant> variants = variantRepository.findByProductIdOrderBySortOrderAscIdAsc("sanxia-biluochun");
        assertThat(variants).extracting(ProductVariant::getSku)
                .containsExactly("sanxia-biluochun-LL150", "sanxia-biluochun-LL300", "sanxia-biluochun-LL600");
        assertThat(variants).extracting(ProductVariant::getLabel).containsExactly("150g (四兩)", "300g (半斤)", "600g (一斤)");
        assertThat(variants).extracting(ProductVariant::getPrice).containsExactly(200, 400, 800);
        assertThat(variants).extracting(ProductVariant::getStock).containsExactly(0, 0, 100);
        assertThat(variants).allMatch(v -> v.getType() == VariantType.LOOSE_LEAF && v.getActive());

        // 期初庫存記入庫存帳：每個規格的帳都等於庫存
        for (ProductVariant variant : variants) {
            assertThat(movementRepository.sumDelta(variant.getId())).isEqualTo(variant.getStock().longValue());
        }

        // 公開商品 API 依建立時間排序 → 維持原本的排列順序
        mockMvc.perform(get("/api/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains(SEED_IDS.toArray())))
                .andExpect(jsonPath("$[0].minPrice").value(200))
                .andExpect(jsonPath("$[0].totalStock").value(100))
                .andExpect(jsonPath("$[0].variants[*].label", contains("150g (四兩)", "300g (半斤)", "600g (一斤)")))
                // 茶品屬性與沖泡建議 (與 V5__tea_profiles.sql 一致)
                .andExpect(jsonPath("$[0].teaProfile.oxidationLevel").value("UNFERMENTED"))
                .andExpect(jsonPath("$[0].teaProfile.flavorTags", contains("FRESH_GRASS", "NUTTY", "FLORAL")))
                .andExpect(jsonPath("$[0].brewGuide.hot.waterTempC").value(80))
                .andExpect(jsonPath("$[0].brewGuide.hot.infusionSeconds", contains(60, 45, 75)))
                .andExpect(jsonPath("$[0].brewGuide.cold.steepHours").value(6))
                .andExpect(jsonPath("$[*].teaProfile.roastLevel", org.hamcrest.Matchers.everyItem(org.hamcrest.Matchers.notNullValue())))
                .andExpect(jsonPath("$[*].brewGuide.hot.waterTempC", org.hamcrest.Matchers.hasSize(8)))
                .andExpect(jsonPath("$[*].brewGuide.cold.teaGrams", org.hamcrest.Matchers.hasSize(8)));
    }

    @Test
    void runningAgainNeverOverwritesAdminEdits() {
        seeder.seedIfEmpty();
        Product edited = productRepository.findById("dongding-oolong").orElseThrow();
        edited.setName("改過的名稱");
        edited.setActive(false);
        productRepository.save(edited);

        assertThat(seeder.seedIfEmpty()).isZero();

        Product reloaded = productRepository.findById("dongding-oolong").orElseThrow();
        assertThat(reloaded.getName()).isEqualTo("改過的名稱");
        assertThat(reloaded.getActive()).isFalse();
        assertThat(productRepository.count()).isEqualTo(8);
        assertThat(variantRepository.count()).isEqualTo(24);
    }

    @Test
    void anyExistingProductSkipsTheSeed() {
        OrderFixtures.saveProduct(productRepository, CUSTOM_ID, "自訂茶品", 500, 1);
        Product custom = productRepository.findById(CUSTOM_ID).orElseThrow();
        custom.setActive(false); // 即使是下架商品也算「已有商品」
        productRepository.save(custom);

        assertThat(seeder.seedIfEmpty()).isZero();
        assertThat(productRepository.count()).isEqualTo(1);
    }

    @Test
    void seedFileHasUniqueValidSkus() {
        List<ProductSeeder.SeedProduct> seeds = seeder.loadSeeds();
        assertThat(seeds).extracting(ProductSeeder.SeedProduct::id).containsExactlyElementsOf(SEED_IDS);
        List<String> skus = seeds.stream().flatMap(p -> p.variants().stream()).map(ProductSeeder.SeedVariant::sku).toList();
        assertThat(skus).hasSize(24).doesNotHaveDuplicates()
                .allMatch(sku -> sku.matches(AdminVariantRequest.SKU_REGEX) || sku.length() <= 150);
        // 每款茶都有完整、符合後台驗證規則的茶品屬性與熱泡 / 冷泡建議
        jakarta.validation.Validator validator = jakarta.validation.Validation.buildDefaultValidatorFactory().getValidator();
        assertThat(seeds).allSatisfy(p -> {
            assertThat(p.teaProfile()).as(p.id()).isNotNull();
            assertThat(p.brewGuide().getHot()).as(p.id()).isNotNull();
            assertThat(p.brewGuide().getCold()).as(p.id()).isNotNull();
            assertThat(validator.validate(p.teaProfile())).as(p.id()).isEmpty();
            assertThat(validator.validate(p.brewGuide())).as(p.id()).isEmpty();
        });
        assertThat(seeds).allSatisfy(p -> {
            assertThat(p.variants()).hasSize(3);
            assertThat(p.variants()).allMatch(v -> v.price() > 0 && v.stock() >= 0);
        });
    }
}
