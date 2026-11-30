package com.chrishsu.taiwanDivineCha.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** GET /api/stores、/api/stores/cities：公開 (不需登入)、依連鎖 / 縣市 / 行政區 / 關鍵字篩選。 */
@SpringBootTest
@AutoConfigureMockMvc
class StoreControllerTest {

    @Autowired private MockMvc mockMvc;

    @Test
    void citiesArePublicAndDataDriven() throws Exception {
        mockMvc.perform(get("/api/stores/cities"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(6)))
                .andExpect(jsonPath("$[0].city").value("台北市"))
                .andExpect(jsonPath("$[0].districts", hasItem("中正區")));
        mockMvc.perform(get("/api/stores/cities").param("chain", "FAMILY_MART"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].city", hasItem("高雄市")));
    }

    @Test
    void searchFiltersByChainCityDistrictAndKeyword() throws Exception {
        mockMvc.perform(get("/api/stores")
                        .param("chain", "SEVEN_ELEVEN").param("city", "台北市").param("district", "中正區"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].storeId").value("109220"))
                .andExpect(jsonPath("$[0].chain").value("SEVEN_ELEVEN"))
                .andExpect(jsonPath("$[0].name").value("7-ELEVEN 博愛門市"))
                .andExpect(jsonPath("$[0].city").value("台北市"))
                .andExpect(jsonPath("$[0].district").value("中正區"))
                .andExpect(jsonPath("$[0].address").value("台北市中正區博愛路40號"));

        mockMvc.perform(get("/api/stores").param("chain", "HI_LIFE").param("city", "高雄市"))
                .andExpect(jsonPath("$", hasSize(5)))
                .andExpect(jsonPath("$[*].name", everyItem(startsWith("萊爾富 "))));

        mockMvc.perform(get("/api/stores").param("q", "逢甲"))
                .andExpect(jsonPath("$[*].address", everyItem(containsString("逢甲"))));

        mockMvc.perform(get("/api/stores").param("limit", "3"))
                .andExpect(jsonPath("$", hasSize(3)));

        mockMvc.perform(get("/api/stores").param("q", "不存在的門市"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void unknownChainIsRejectedWithMessage() throws Exception {
        mockMvc.perform(get("/api/stores").param("chain", "OK_MART"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", is("查詢條件「chain」格式不正確。")));
    }
}
