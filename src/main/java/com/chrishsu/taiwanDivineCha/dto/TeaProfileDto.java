package com.chrishsu.taiwanDivineCha.dto;

import com.chrishsu.taiwanDivineCha.constant.CaffeineLevel;
import com.chrishsu.taiwanDivineCha.constant.FlavorTag;
import com.chrishsu.taiwanDivineCha.constant.OxidationLevel;
import com.chrishsu.taiwanDivineCha.constant.RoastLevel;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 茶品屬性 (回應、後台請求與 seed/products.json 共用)。有填就要整組填寫；整組為 null 代表沒有茶品資料。
 * 驗證規則與前端 core/validators/product-rules.ts 的 TEA_PROFILE_LIMITS 一致。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TeaProfileDto {

    @NotNull(message = "請選擇焙火程度。")
    private RoastLevel roastLevel;

    @NotNull(message = "請選擇發酵程度。")
    private OxidationLevel oxidationLevel;

    @NotNull(message = "請選擇咖啡因含量。")
    private CaffeineLevel caffeineLevel;

    /** 1–5 個，重複的會被合併。 */
    @NotNull(message = "風味標籤請選 1–5 個。")
    @Size(min = 1, max = 5, message = "風味標籤請選 1–5 個。")
    private List<@NotNull(message = "風味標籤不正確。") FlavorTag> flavorTags;
}
