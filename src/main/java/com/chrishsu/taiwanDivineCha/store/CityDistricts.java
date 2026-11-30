package com.chrishsu.taiwanDivineCha.store;

import java.util.List;

/** GET /api/stores/cities 的一項：縣市與其有門市的行政區 (供前端串聯下拉選單)。 */
public record CityDistricts(String city, List<String> districts) {
}
