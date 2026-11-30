package com.chrishsu.taiwanDivineCha.store;

import com.chrishsu.taiwanDivineCha.constant.StoreChain;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 從 CSV 載入的唯讀門市目錄 (啟動時讀一次，之後全部在記憶體中查詢)。
 * 預設使用內建的 classpath:stores/convenience-stores.csv —— 那是「示範資料」，正式上線前需以 STORE_CATALOG
 * 指向官方門市清單 (例如 file:/data/stores.csv)。CSV 格式錯誤時啟動失敗，避免帶著壞資料上線。
 */
@Slf4j
@Component
public class CsvStoreCatalog implements StoreCatalog {

    static final String DEFAULT_LOCATION = "classpath:stores/convenience-stores.csv";
    private static final Pattern STORE_ID = Pattern.compile("^\\d{6}$");

    private final List<ConvenienceStore> stores;
    private final Map<String, ConvenienceStore> byChainAndId;

    @Autowired
    public CsvStoreCatalog(ResourceLoader resourceLoader,
                           @Value("${app.stores.catalog:" + DEFAULT_LOCATION + "}") String location) {
        this(load(resourceLoader.getResource(location), location));
        if (DEFAULT_LOCATION.equals(location)) {
            log.warn("Store catalog: using the bundled SAMPLE data ({} stores), not verified real branches. "
                    + "Set STORE_CATALOG to an official store list before launch.", stores.size());
        } else {
            log.info("Store catalog: loaded {} stores from {}", stores.size(), location);
        }
    }

    /** 測試用：直接給定門市清單。 */
    CsvStoreCatalog(List<ConvenienceStore> stores) {
        this.stores = List.copyOf(stores);
        Map<String, ConvenienceStore> index = new HashMap<>();
        for (ConvenienceStore store : this.stores) {
            if (index.put(key(store.chain(), store.storeId()), store) != null) {
                throw new IllegalStateException("Duplicate store id " + store.chain() + " " + store.storeId());
            }
        }
        this.byChainAndId = Map.copyOf(index);
    }

    @Override
    public List<CityDistricts> cities(StoreChain chain) {
        Map<String, Set<String>> cities = new LinkedHashMap<>();
        for (ConvenienceStore store : stores) {
            if (chain == null || store.chain() == chain) {
                cities.computeIfAbsent(store.city(), c -> new LinkedHashSet<>()).add(store.district());
            }
        }
        return cities.entrySet().stream()
                .map(e -> new CityDistricts(e.getKey(), List.copyOf(e.getValue())))
                .toList();
    }

    @Override
    public List<ConvenienceStore> search(StoreChain chain, String city, String district, String keyword, int limit) {
        String cityKey = normalizeOrNull(city);
        String districtKey = normalizeOrNull(district);
        String keywordKey = normalizeOrNull(keyword);
        int max = Math.min(Math.max(limit, 1), MAX_RESULTS);
        return stores.stream()
                .filter(s -> chain == null || s.chain() == chain)
                .filter(s -> cityKey == null || normalize(s.city()).equals(cityKey))
                .filter(s -> districtKey == null || normalize(s.district()).equals(districtKey))
                .filter(s -> keywordKey == null
                        || normalize(s.name()).contains(keywordKey)
                        || normalize(s.address()).contains(keywordKey)
                        || s.storeId().contains(keywordKey))
                .limit(max)
                .toList();
    }

    @Override
    public Optional<ConvenienceStore> find(StoreChain chain, String storeId) {
        if (chain == null || storeId == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(byChainAndId.get(key(chain, storeId.trim())));
    }

    // ---- 載入 ----

    static List<ConvenienceStore> load(Resource resource, String location) {
        if (!resource.exists()) {
            throw new IllegalStateException("Store catalog not found: " + location);
        }
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(resource.getInputStream(), StandardCharsets.UTF_8))) {
            return parse(reader.lines().toList(), location);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read store catalog: " + location, e);
        }
    }

    /** 解析 CSV：略過空行與 # 註解，第一個資料行為表頭。任何錯誤都指出行號。 */
    static List<ConvenienceStore> parse(List<String> lines, String location) {
        List<ConvenienceStore> result = new ArrayList<>();
        Map<StoreChain, Set<String>> seenIds = new EnumMap<>(StoreChain.class);
        boolean headerSeen = false;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i).strip();
            if (i == 0 && line.startsWith("﻿")) {
                line = line.substring(1); // UTF-8 BOM
            }
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            if (!headerSeen) {
                headerSeen = true;
                if (line.toLowerCase(Locale.ROOT).startsWith("chain,")) {
                    continue;
                }
            }
            int lineNo = i + 1;
            String[] cols = line.split(",", -1);
            if (cols.length != 6) {
                throw invalid(location, lineNo, "expected 6 columns but found " + cols.length);
            }
            StoreChain chain;
            try {
                chain = StoreChain.valueOf(cols[0].strip());
            } catch (IllegalArgumentException e) {
                throw invalid(location, lineNo, "unknown chain '" + cols[0].strip() + "'");
            }
            String storeId = cols[1].strip();
            if (!STORE_ID.matcher(storeId).matches()) {
                throw invalid(location, lineNo, "store id must be 6 digits");
            }
            if (!seenIds.computeIfAbsent(chain, c -> new LinkedHashSet<>()).add(storeId)) {
                throw invalid(location, lineNo, "duplicate store id " + chain + " " + storeId);
            }
            String name = cols[2].strip();
            String city = cols[3].strip();
            String district = cols[4].strip();
            String address = cols[5].strip();
            if (name.isEmpty() || city.isEmpty() || district.isEmpty() || address.isEmpty()) {
                throw invalid(location, lineNo, "name, city, district and address are required");
            }
            result.add(new ConvenienceStore(storeId, chain, name, city, district, address));
        }
        if (result.isEmpty()) {
            throw new IllegalStateException("Store catalog is empty: " + location);
        }
        return result;
    }

    private static IllegalStateException invalid(String location, int lineNo, String reason) {
        return new IllegalStateException("Invalid store catalog " + location + " line " + lineNo + ": " + reason);
    }

    // ---- 比對 ----

    private static String key(StoreChain chain, String storeId) {
        return chain.name() + ":" + storeId;
    }

    /** 搜尋用正規化：小寫、「臺」視同「台」、去除所有空白。 */
    static String normalize(String value) {
        return value.replace('臺', '台').toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
    }

    private static String normalizeOrNull(String value) {
        if (value == null) {
            return null;
        }
        String normalized = normalize(value);
        return normalized.isEmpty() ? null : normalized;
    }
}
