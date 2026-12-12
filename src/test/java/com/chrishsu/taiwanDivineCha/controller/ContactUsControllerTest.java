package com.chrishsu.taiwanDivineCha.controller;

import com.chrishsu.taiwanDivineCha.model.ContactUs;
import com.chrishsu.taiwanDivineCha.repository.ContactUsRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** /api/contactUs：公開端點，改用 DTO + 驗證，且用戶端無法透過 id 覆寫既有資料。 */
@SpringBootTest
@AutoConfigureMockMvc
class ContactUsControllerTest {

    private static final String VALID = """
            {"inquiryItem":"企業禮盒","companyName":"測試公司","contactPerson":"王小明",
             "contactPhone":"02-1234-5678","email":"buyer@example.com",
             "estimatedQuantity":100,"budgetPerUnit":"$500 - $1,000",
             "deliveryDate":"2026-12-31","remarks":"請報價"}
            """;

    @Autowired private MockMvc mockMvc;
    @Autowired private ContactUsRepository contactUsRepository;

    @BeforeEach
    void setUp() {
        contactUsRepository.deleteAll();
    }

    private static MockHttpServletRequestBuilder submit(String body) {
        return post("/api/contactUs").contentType(MediaType.APPLICATION_JSON).content(body);
    }

    @Test
    void validSubmissionIsSaved() throws Exception {
        mockMvc.perform(submit(VALID))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true));

        List<ContactUs> rows = contactUsRepository.findAll();
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).getCompanyName()).isEqualTo("測試公司");
        assertThat(rows.get(0).getDeliveryDate()).isNotNull();
    }

    @Test
    void companyNameIsOptionalForCustomerQuestions() throws Exception {
        mockMvc.perform(submit("""
                        {"inquiryItem":"訂單／退換貨問題","contactPerson":"王小明",
                         "contactPhone":"0912345678","email":"buyer@example.com","remarks":"想退貨"}
                        """))
                .andExpect(status().isCreated());

        assertThat(contactUsRepository.findAll()).singleElement()
                .satisfies(row -> assertThat(row.getCompanyName()).isNull());

        mockMvc.perform(submit(VALID.replace("測試公司", "  "))).andExpect(status().isCreated());
        assertThat(contactUsRepository.findAll()).filteredOn(row -> row.getCompanyName() != null).isEmpty();
    }

    @Test
    void remarksUpTo2000CharactersAreStored() throws Exception {
        String longRemarks = "茶".repeat(2000);
        mockMvc.perform(submit(VALID.replace("請報價", longRemarks)))
                .andExpect(status().isCreated());
        assertThat(contactUsRepository.findAll().get(0).getRemarks()).isEqualTo(longRemarks);

        mockMvc.perform(submit(VALID.replace("請報價", longRemarks + "茶")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("備註最多 2000 字"));
    }

    @Test
    void clientSuppliedIdCannotOverwriteExistingRow() throws Exception {
        ContactUs existing = new ContactUs();
        existing.setInquiryItem("原詢問");
        existing.setCompanyName("原公司");
        existing.setContactPerson("原聯絡人");
        existing.setContactPhone("0912345678");
        existing.setEmail("original@example.com");
        Integer existingId = contactUsRepository.save(existing).getId();

        String attack = VALID.replaceFirst("\\{", "{\"id\":" + existingId + ",");
        mockMvc.perform(submit(attack)).andExpect(status().isCreated());

        assertThat(contactUsRepository.count()).isEqualTo(2);
        assertThat(contactUsRepository.findById(existingId).orElseThrow().getCompanyName()).isEqualTo("原公司");
    }

    @Test
    void missingRequiredFieldReturns400WithMessage() throws Exception {
        mockMvc.perform(submit("{\"inquiryItem\":\"企業禮盒\",\"companyName\":\"測試公司\","
                        + "\"contactPerson\":\"王小明\",\"contactPhone\":\"0912345678\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("請填寫電子郵件"))
                .andExpect(jsonPath("$.message").value("請填寫電子郵件"))
                .andExpect(jsonPath("$.errors.email").value("請填寫電子郵件"));
        assertThat(contactUsRepository.count()).isZero();
    }

    @Test
    void invalidPhoneOrEmailReturns400() throws Exception {
        mockMvc.perform(submit(VALID.replace("02-1234-5678", "<script>")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("聯絡電話格式不正確"));
        mockMvc.perform(submit(VALID.replace("buyer@example.com", "not-an-email")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("電子郵件格式不正確"));
        assertThat(contactUsRepository.count()).isZero();
    }

    @Test
    void malformedJsonValueReturns400() throws Exception {
        mockMvc.perform(submit(VALID.replace("2026-12-31", "not-a-date")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("資料格式不正確，請重新整理頁面後再試。"));
    }
}
