package com.chrishsu.taiwanDivineCha.bootstrap;

import com.chrishsu.taiwanDivineCha.constant.ProductCategory;
import com.chrishsu.taiwanDivineCha.model.Product;
import com.chrishsu.taiwanDivineCha.repository.ProductRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
    @Autowired private MockMvc mockMvc;

    @BeforeEach
    @AfterEach
    void cleanUp() {
        productRepository.deleteAllById(SEED_IDS);
        productRepository.deleteAllById(List.of(CUSTOM_ID));
    }

    @Test
    void emptyCatalogGetsTheEightDefaultTeasInOriginalOrder() throws Exception {
        assertThat(productRepository.count()).as("other test classes must clean up their products").isZero();

        assertThat(seeder.seedIfEmpty()).isEqualTo(8);

        assertThat(productRepository.count()).isEqualTo(8);
        Product first = productRepository.findById("sanxia-biluochun").orElseThrow();
        assertThat(first.getName()).isEqualTo("三峽碧螺春綠");
        assertThat(first.getCategory()).isEqualTo(ProductCategory.GREEN_TEA);
        assertThat(first.getPrice()).isEqualTo(800);
        assertThat(first.getStock()).isEqualTo(100);
        assertThat(first.getActive()).isTrue();
        assertThat(first.getFeatures()).containsExactly("手工採摘", "清香甘醇", "高山綠茶");
        assertThat(first.getDetailImages()).isEmpty();
        assertThat(productRepository.findAll()).allMatch(Product::getActive);

        // 公開商品 API 依建立時間排序 → 與 product.sql 的順序相同
        mockMvc.perform(get("/api/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains(SEED_IDS.toArray())));
    }

    @Test
    void runningAgainNeverOverwritesAdminEdits() {
        seeder.seedIfEmpty();
        Product edited = productRepository.findById("dongding-oolong").orElseThrow();
        edited.setPrice(1234);
        edited.setActive(false);
        productRepository.save(edited);

        assertThat(seeder.seedIfEmpty()).isZero();

        Product reloaded = productRepository.findById("dongding-oolong").orElseThrow();
        assertThat(reloaded.getPrice()).isEqualTo(1234);
        assertThat(reloaded.getActive()).isFalse();
        assertThat(productRepository.count()).isEqualTo(8);
    }

    @Test
    void anyExistingProductSkipsTheSeed() {
        Product custom = new Product();
        custom.setId(CUSTOM_ID);
        custom.setName("自訂茶品");
        custom.setCategory(ProductCategory.BLACK_TEA);
        custom.setImageUrl("assets/products/x.jpg");
        custom.setPrice(500);
        custom.setStock(1);
        custom.setActive(false); // 即使是下架商品也算「已有商品」
        productRepository.save(custom);

        assertThat(seeder.seedIfEmpty()).isZero();
        assertThat(productRepository.count()).isEqualTo(1);
    }

    @Test
    void seedFileMatchesTheReferenceSql() throws IOException {
        String sql = new ClassPathResource("sql/product.sql").getContentAsString(StandardCharsets.UTF_8);
        // 每一列 VALUES：('id', 'name', 'CATEGORY', 'image', '[...]', 'description', price, stock, ...
        Matcher row = Pattern.compile("^\\s*\\('([^']+)', '([^']+)', '([A-Z_]+)', '([^']+)', '[^']*', '[^']*', (\\d+), (\\d+),",
                Pattern.MULTILINE).matcher(sql);
        List<String> fromSql = new ArrayList<>();
        while (row.find()) {
            fromSql.add(String.join("|", row.group(1), row.group(2), row.group(3), row.group(4), row.group(5), row.group(6)));
        }

        List<String> fromSeed = seeder.loadSeeds().stream()
                .map(p -> String.join("|", p.id(), p.name(), p.category().name(), p.imageUrl(),
                        p.price().toString(), p.stock().toString()))
                .toList();

        assertThat(fromSql).hasSize(8);
        assertThat(fromSeed).containsExactlyElementsOf(fromSql);
        assertThat(fromSeed).extracting(s -> s.substring(0, s.indexOf('|'))).containsExactlyElementsOf(SEED_IDS);
    }
}
