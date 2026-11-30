package com.chrishsu.taiwanDivineCha.store;

import com.chrishsu.taiwanDivineCha.constant.StoreChain;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 門市目錄：載入內建 CSV、依連鎖 / 縣市 / 行政區 / 關鍵字篩選、筆數上限、CSV 格式檢查。 */
class CsvStoreCatalogTest {

    private static final String LOCATION = "classpath:stores/convenience-stores.csv";

    private final CsvStoreCatalog catalog = new CsvStoreCatalog(
            CsvStoreCatalog.load(new ClassPathResource("stores/convenience-stores.csv"), LOCATION));

    private List<ConvenienceStore> search(StoreChain chain, String city, String district, String keyword) {
        return catalog.search(chain, city, district, keyword, 200);
    }

    @Test
    void bundledCatalogCoversAllChainsAcrossMajorCities() {
        List<ConvenienceStore> all = search(null, null, null, null);
        assertThat(all).hasSize(81);
        for (StoreChain chain : StoreChain.values()) {
            assertThat(all).filteredOn(s -> s.chain() == chain).hasSize(27);
        }
        assertThat(all).allSatisfy(s -> {
            assertThat(s.storeId()).matches("\\d{6}");
            assertThat(s.address()).startsWith(s.city() + s.district());
        });

        assertThat(catalog.cities(null)).extracting(CityDistricts::city)
                .containsExactly("台北市", "新北市", "桃園市", "台中市", "台南市", "高雄市");
        assertThat(catalog.cities(StoreChain.HI_LIFE)).hasSize(6);
        assertThat(catalog.cities(null).get(0).districts()).startsWith("中正區", "大安區");
    }

    @Test
    void filtersByChainCityAndDistrict() {
        assertThat(search(StoreChain.HI_LIFE, "台中市", null, null))
                .hasSize(4)
                .allSatisfy(s -> {
                    assertThat(s.chain()).isEqualTo(StoreChain.HI_LIFE);
                    assertThat(s.city()).isEqualTo("台中市");
                    assertThat(s.name()).startsWith("萊爾富 ");
                });

        assertThat(search(null, "台北市", "中正區", null))
                .extracting(ConvenienceStore::chain)
                .containsExactlyInAnyOrder(StoreChain.SEVEN_ELEVEN, StoreChain.FAMILY_MART, StoreChain.HI_LIFE);

        assertThat(search(StoreChain.FAMILY_MART, "台北市", "中正區", null))
                .singleElement()
                .satisfies(s -> assertThat(s.name()).isEqualTo("全家便利商店 重慶店"));

        assertThat(search(null, "花蓮縣", null, null)).isEmpty();
    }

    @Test
    void keywordMatchesNameAddressOrStoreIdIgnoringSpacesAndTaiVariant() {
        assertThat(search(null, null, null, "博愛"))
                .extracting(ConvenienceStore::storeId)
                .contains("109220");
        assertThat(search(null, null, null, "109220"))
                .singleElement()
                .satisfies(s -> assertThat(s.name()).isEqualTo("7-ELEVEN 博愛門市"));
        assertThat(search(null, null, null, "重慶南路")) // 依地址
                .extracting(ConvenienceStore::name)
                .contains("全家便利商店 重慶店");
        assertThat(search(null, null, null, " 博 愛 ")).isNotEmpty();                       // 忽略空白
        assertThat(search(null, null, null, "臺北市中正區博愛路")).hasSize(1);                // 「臺」視同「台」
        assertThat(search(StoreChain.SEVEN_ELEVEN, "臺北市", "中正區", null)).hasSize(1);
        assertThat(search(null, null, null, "7-eleven")).hasSize(27);                       // 不分大小寫
    }

    @Test
    void resultsAreCappedAndFindIsExact() {
        assertThat(catalog.search(null, null, null, null, 5)).hasSize(5);
        assertThat(catalog.search(null, null, null, null, 0)).hasSize(1);
        assertThat(catalog.search(null, null, null, null, 10_000)).hasSize(81); // 上限 200

        assertThat(catalog.find(StoreChain.SEVEN_ELEVEN, "109220")).isPresent();
        assertThat(catalog.find(StoreChain.FAMILY_MART, "109220")).isEmpty(); // 店號屬於別的連鎖
        assertThat(catalog.find(null, "109220")).isEmpty();
        assertThat(catalog.find(StoreChain.SEVEN_ELEVEN, null)).isEmpty();
    }

    @Test
    void malformedCatalogFailsWithLineNumber() {
        String header = "chain,storeId,name,city,district,address";
        String good = "SEVEN_ELEVEN,123456,7-ELEVEN 測試門市,台北市,中正區,台北市中正區博愛路1號";

        assertThatThrownBy(() -> CsvStoreCatalog.parse(List.of("# comment", header, good, good), "test.csv"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("line 4").hasMessageContaining("duplicate store id");
        assertThatThrownBy(() -> CsvStoreCatalog.parse(List.of(header, good.replace("123456", "12345")), "test.csv"))
                .hasMessageContaining("line 2").hasMessageContaining("6 digits");
        assertThatThrownBy(() -> CsvStoreCatalog.parse(List.of(header, good.replace("SEVEN_ELEVEN", "OK_MART")), "test.csv"))
                .hasMessageContaining("unknown chain 'OK_MART'");
        assertThatThrownBy(() -> CsvStoreCatalog.parse(List.of(header, good + ",extra"), "test.csv"))
                .hasMessageContaining("expected 6 columns");
        assertThatThrownBy(() -> CsvStoreCatalog.parse(List.of(header, good.replace("台北市中正區博愛路1號", " ")), "test.csv"))
                .hasMessageContaining("required");
        assertThatThrownBy(() -> CsvStoreCatalog.parse(List.of("# only comments", header), "test.csv"))
                .hasMessageContaining("empty");

        // 同一個店號可以出現在不同連鎖
        assertThat(CsvStoreCatalog.parse(List.of(header, good, good.replace("SEVEN_ELEVEN", "HI_LIFE")), "test.csv"))
                .hasSize(2);
    }
}
