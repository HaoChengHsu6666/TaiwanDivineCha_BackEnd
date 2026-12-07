package com.chrishsu.taiwanDivineCha.dto.admin;

import com.chrishsu.taiwanDivineCha.dto.BrewGuideDto;
import com.chrishsu.taiwanDivineCha.dto.TeaProfileDto;
import jakarta.validation.Valid;
import lombok.Data;

/**
 * 後台修改茶品屬性與沖泡建議 (PUT /api/admin/products/{id}/tea-profile)：整組取代，null 代表清除。
 * 與商品本身的 PUT 分開，舊版後台儲存商品時不會把茶品資料清掉。
 */
@Data
public class TeaProfileRequest {

    @Valid
    private TeaProfileDto teaProfile;

    @Valid
    private BrewGuideDto brewGuide;
}
