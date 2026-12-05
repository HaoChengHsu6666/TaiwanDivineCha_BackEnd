package com.chrishsu.taiwanDivineCha.controller;

import com.chrishsu.taiwanDivineCha.constant.Role;
import com.chrishsu.taiwanDivineCha.repository.CartRepository;
import com.chrishsu.taiwanDivineCha.repository.OrderRepository;
import com.chrishsu.taiwanDivineCha.repository.ProductRepository;
import com.chrishsu.taiwanDivineCha.repository.ProductVariantRepository;
import com.chrishsu.taiwanDivineCha.repository.InventoryMovementRepository;
import com.chrishsu.taiwanDivineCha.repository.UserRepository;
import com.chrishsu.taiwanDivineCha.security.JwtUtil;
import com.chrishsu.taiwanDivineCha.support.OrderFixtures;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import static com.chrishsu.taiwanDivineCha.support.OrderFixtures.authed;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * POST /api/admin/products/images 與 GET /uploads/**：
 * 只有 ADMIN 能上傳；只接受真的 JPEG / PNG / WebP (依內容判斷，不看副檔名)；檔名一律 UUID；
 * 上傳的檔案匿名可讀並可長期快取；超過大小在真實 Tomcat 上也回 413 JSON。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
class AdminProductImageUploadTest {

    private static final Path UPLOAD_ROOT = createUploadRoot();
    private static final Path PRODUCT_DIR = UPLOAD_ROOT.resolve("products");
    private static final String URL_PATTERN = "/uploads/products/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.";
    /** 1×1 有損 WebP。 */
    private static final byte[] WEBP = Base64.getDecoder().decode("UklGRiQAAABXRUJQVlA4IBgAAAAwAQCdASoBAAEAAwA0JaQAA3AA/vuUAAA=");

    @Autowired private MockMvc mockMvc;
    @Autowired private TestRestTemplate restTemplate;
    @Autowired private UserRepository userRepository;
    @Autowired private CartRepository cartRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private ProductVariantRepository variantRepository;
    @Autowired private InventoryMovementRepository movementRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtUtil jwtUtil;

    private OrderFixtures fixtures;
    private String adminToken;
    private String userToken;

    private static Path createUploadRoot() {
        try {
            return Files.createTempDirectory("tdc-upload-test");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void uploadDir(DynamicPropertyRegistry registry) {
        registry.add("app.upload.dir", UPLOAD_ROOT::toString);
    }

    @AfterAll
    static void deleteUploads() throws IOException {
        try (Stream<Path> paths = Files.walk(UPLOAD_ROOT)) {
            paths.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        }
    }

    @BeforeEach
    void setUp() {
        fixtures = new OrderFixtures(mockMvc, userRepository, cartRepository, orderRepository, productRepository,
                passwordEncoder, jwtUtil, variantRepository, movementRepository);
        cleanUp();
        adminToken = fixtures.tokenFor(fixtures.saveUser("admin@example.com", Role.ADMIN));
        userToken = fixtures.tokenFor(fixtures.saveUser("buyer@example.com", Role.USER));
    }

    @AfterEach
    void cleanUp() {
        fixtures.cleanUp(List.of());
    }

    // ---- 測試用圖片 ----

    private static byte[] image(String format, int width, int height, int type) throws IOException {
        BufferedImage img = new BufferedImage(width, height, type);
        var g = img.createGraphics();
        g.setColor(new Color(60, 130, 80));
        g.fillRect(0, 0, width / 2, height / 2);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertThat(ImageIO.write(img, format, out)).as("writer for " + format).isTrue();
        return out.toByteArray();
    }

    private static byte[] png() throws IOException {
        return image("png", 40, 30, BufferedImage.TYPE_INT_RGB);
    }

    private ResultActions upload(String token, String filename, String contentType, byte[] bytes) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", filename, contentType, bytes);
        var request = multipart("/api/admin/products/images").file(file);
        return mockMvc.perform(token == null ? request : authed(request, token));
    }

    private String uploadedUrl(ResultActions result) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.url");
    }

    private static long storedFileCount() throws IOException {
        if (!Files.exists(PRODUCT_DIR)) {
            return 0;
        }
        try (Stream<Path> files = Files.list(PRODUCT_DIR)) {
            return files.count();
        }
    }

    // ---- 成功案例 ----

    @Test
    void pngIsStoredUnderUuidAndServedPubliclyWithLongCache() throws Exception {
        byte[] bytes = png();
        String url = uploadedUrl(upload(adminToken, "茶葉.png", "image/png", bytes)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.url", matchesPattern(URL_PATTERN + "png"))));

        Path stored = PRODUCT_DIR.resolve(url.substring("/uploads/products/".length()));
        assertThat(stored).exists();
        assertThat(Files.readAllBytes(stored)).isEqualTo(bytes);

        mockMvc.perform(get(url)) // 不需要登入
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(content().bytes(bytes))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("max-age=2592000")))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
    }

    @Test
    void jpegWithPathTraversalFilenameIsStoredSafely() throws Exception {
        byte[] bytes = image("jpg", 50, 40, BufferedImage.TYPE_INT_RGB);
        String url = uploadedUrl(upload(adminToken, "../../../etc/passwd.jpg", "image/jpeg", bytes)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.url", matchesPattern(URL_PATTERN + "jpg"))));

        assertThat(url).doesNotContain("passwd", "..");
        try (Stream<Path> all = Files.walk(UPLOAD_ROOT)) {
            assertThat(all.filter(Files::isRegularFile))
                    .allSatisfy(p -> assertThat(p.getParent()).isEqualTo(PRODUCT_DIR));
        }
        mockMvc.perform(get(url))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_JPEG));
    }

    @Test
    void webpIsAccepted() throws Exception {
        String url = uploadedUrl(upload(adminToken, "tea.webp", "image/webp", WEBP)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.url", matchesPattern(URL_PATTERN + "webp"))));

        mockMvc.perform(get(url)).andExpect(status().isOk()).andExpect(content().bytes(WEBP));
    }

    @Test
    void extensionFollowsActualContentNotTheDeclaredName() throws Exception {
        // 真正的 PNG，但檔名與 MIME 標成 JPEG → 依內容存成 .png
        upload(adminToken, "photo.jpg", "image/jpeg", png())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.url", matchesPattern(URL_PATTERN + "png")));
    }

    // ---- 拒絕案例 ----

    @Test
    void nonImagesAndUnsupportedFormatsAreRejected() throws Exception {
        long before = storedFileCount();

        upload(adminToken, "fake.png", "image/png", "<html>not an image</html>".getBytes())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("不是有效的圖片")));
        upload(adminToken, "animated.png", "image/png", image("gif", 20, 20, BufferedImage.TYPE_INT_RGB))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("只接受 JPEG、PNG 或 WebP")));
        upload(adminToken, "tea.png", "text/plain", png())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("只接受 JPEG、PNG 或 WebP")));
        byte[] truncated = java.util.Arrays.copyOf(png(), 40);
        upload(adminToken, "broken.png", "image/png", truncated)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("不是有效的圖片")));
        upload(adminToken, "empty.png", "image/png", new byte[0])
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("請選擇要上傳的圖片。"));
        mockMvc.perform(authed(multipart("/api/admin/products/images").param("other", "x"), adminToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("請選擇要上傳的圖片。"));

        assertThat(storedFileCount()).isEqualTo(before);
    }

    @Test
    void hugeDimensionsAreRejectedBeforeDecoding() throws Exception {
        // 8000×8000 的 1-bit PNG 檔案很小，但解碼後有 6400 萬像素
        upload(adminToken, "bomb.png", "image/png", image("png", 8000, 8000, BufferedImage.TYPE_BYTE_BINARY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("圖片尺寸過大")));
    }

    @Test
    void fileOverTheSizeLimitIsRejected() throws Exception {
        upload(adminToken, "big.png", "image/png", new byte[5 * 1024 * 1024 + 1])
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.message").value("檔案太大，請上傳 5 MB 以內的圖片。"));
    }

    @Test
    void realServerMultipartLimitReturns413Json() {
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        HttpHeaders partHeaders = new HttpHeaders();
        partHeaders.setContentType(MediaType.IMAGE_PNG);
        body.add("file", new HttpEntity<>(new ByteArrayResource(new byte[6 * 1024 * 1024]) {
            @Override
            public String getFilename() {
                return "huge.png";
            }
        }, partHeaders));
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        headers.setBearerAuth(adminToken);

        ResponseEntity<String> response = restTemplate.postForEntity(
                "/api/admin/products/images", new HttpEntity<>(body, headers), String.class);

        assertThat(response.getStatusCode().value()).isEqualTo(413);
        assertThat(response.getBody()).contains("檔案太大，請上傳 5 MB 以內的圖片。");
    }

    @Test
    void onlyAdminsCanUpload() throws Exception {
        long before = storedFileCount();
        upload(null, "tea.png", "image/png", png()).andExpect(status().isUnauthorized());
        upload(userToken, "tea.png", "image/png", png()).andExpect(status().isForbidden());
        assertThat(storedFileCount()).isEqualTo(before);
    }

    @Test
    void unknownUploadIsNotFound() throws Exception {
        mockMvc.perform(get("/uploads/products/00000000-0000-0000-0000-000000000000.png"))
                .andExpect(status().isNotFound());
    }
}
