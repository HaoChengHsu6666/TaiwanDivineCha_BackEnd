package com.chrishsu.taiwanDivineCha.controller;

import com.chrishsu.taiwanDivineCha.constant.Role;
import com.chrishsu.taiwanDivineCha.model.User;
import com.chrishsu.taiwanDivineCha.repository.CartRepository;
import com.chrishsu.taiwanDivineCha.repository.OrderRepository;
import com.chrishsu.taiwanDivineCha.repository.ProductRepository;
import com.chrishsu.taiwanDivineCha.repository.ProductVariantRepository;
import com.chrishsu.taiwanDivineCha.repository.InventoryMovementRepository;
import com.chrishsu.taiwanDivineCha.repository.UserRepository;
import com.chrishsu.taiwanDivineCha.security.JwtUtil;
import com.chrishsu.taiwanDivineCha.service.AdminUserService;
import com.chrishsu.taiwanDivineCha.support.OrderFixtures;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static com.chrishsu.taiwanDivineCha.support.OrderFixtures.authed;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * /api/admin/users：只有 ADMIN 能用；列表可搜尋 / 篩選 / 分頁且不含敏感欄位；
 * 可升級 / 降級其他會員並立即生效；不能改自己；不能讓管理員一個都不剩 (含兩位管理員同時互相降級)。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class AdminUserControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private CartRepository cartRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private ProductVariantRepository variantRepository;
    @Autowired private InventoryMovementRepository movementRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtUtil jwtUtil;
    @Autowired private AdminUserService adminUserService;

    private OrderFixtures fixtures;
    private User admin;
    private User alice;
    private User bob;
    private User pending;
    private String adminToken;
    private String aliceToken;

    @BeforeEach
    void setUp() {
        fixtures = new OrderFixtures(mockMvc, userRepository, cartRepository, orderRepository, productRepository,
                passwordEncoder, jwtUtil, variantRepository, movementRepository);
        cleanUp();
        // 建立順序 = 列表預設排序的反向 (新到舊)
        admin = fixtures.saveUser("admin@example.com", Role.ADMIN);
        alice = fixtures.saveUser("alice@example.com", Role.USER);
        alice.setName("王小明");
        alice = userRepository.save(alice);
        bob = fixtures.saveUser("Bob.Chen@Example.com", Role.USER);
        pending = new User();
        pending.setEmail("pending@example.com"); // 尚未完成 Email 驗證
        pending = userRepository.save(pending);
        adminToken = fixtures.tokenFor(admin);
        aliceToken = fixtures.tokenFor(alice);
    }

    @AfterEach
    void cleanUp() {
        fixtures.cleanUp(List.of());
    }

    private ResultActions changeRole(String token, Integer userId, String json) throws Exception {
        return mockMvc.perform(authed(put("/api/admin/users/" + userId + "/role"), token)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions list(String query) throws Exception {
        return mockMvc.perform(authed(get("/api/admin/users" + query), adminToken));
    }

    private Role roleOf(User user) {
        return userRepository.findById(user.getUserId()).orElseThrow().getRole();
    }

    private long adminCount() {
        return userRepository.findAll().stream().filter(u -> u.getRole() == Role.ADMIN).count();
    }

    @Test
    void requiresAdminRole() throws Exception {
        mockMvc.perform(get("/api/admin/users")).andExpect(status().isUnauthorized());
        mockMvc.perform(authed(get("/api/admin/users"), aliceToken)).andExpect(status().isForbidden());
        changeRole(aliceToken, alice.getUserId(), "{\"role\":\"ADMIN\"}").andExpect(status().isForbidden());

        assertThat(roleOf(alice)).isEqualTo(Role.USER);
    }

    @Test
    void listsSafeFieldsNewestFirstAndFlagsTheCurrentAdmin() throws Exception {
        String body = list("")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(4))
                .andExpect(jsonPath("$.content[*].email", contains(
                        "pending@example.com", "Bob.Chen@Example.com", "alice@example.com", "admin@example.com")))
                .andExpect(jsonPath("$.content[0].isEmailVerified").value(false))
                .andExpect(jsonPath("$.content[1].isEmailVerified").value(true))
                .andExpect(jsonPath("$.content[2].name").value("王小明"))
                .andExpect(jsonPath("$.content[3].role").value("ADMIN"))
                .andExpect(jsonPath("$.content[3].self").value(true))
                .andExpect(jsonPath("$.content[2].self").value(false))
                .andExpect(jsonPath("$.content[0].createdDate").exists())
                .andReturn().getResponse().getContentAsString();

        // 不可外洩密碼雜湊或驗證 / 重設 token
        assertThat(body).doesNotContain("password", "Token", "$2a$");
    }

    @Test
    void filtersByKeywordAndRoleAndPaginates() throws Exception {
        list("?q=BOB.CHEN").andExpect(jsonPath("$.content[*].email", contains("Bob.Chen@Example.com"))); // 不分大小寫
        list("?q=小明").andExpect(jsonPath("$.content[*].email", contains("alice@example.com")));     // 依姓名
        list("?q=%25").andExpect(jsonPath("$.totalElements").value(0));                               // % 不是萬用字元
        list("?role=ADMIN").andExpect(jsonPath("$.content[*].email", contains("admin@example.com")));
        list("?role=USER").andExpect(jsonPath("$.totalElements").value(3));
        list("?q=example&role=USER&size=2")
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2));
        list("?role=USER&size=2&page=1").andExpect(jsonPath("$.content[*].email", contains("alice@example.com")));
        list("?role=OWNER")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("role")));
    }

    @Test
    void promotingAndDemotingAnotherUserTakesEffectImmediately(CapturedOutput output) throws Exception {
        changeRole(adminToken, alice.getUserId(), "{\"role\":\"ADMIN\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"))
                .andExpect(jsonPath("$.self").value(false));
        assertThat(roleOf(alice)).isEqualTo(Role.ADMIN);
        mockMvc.perform(authed(get("/api/admin/users"), aliceToken)).andExpect(status().isOk()); // 同一個 JWT 立即可用

        changeRole(adminToken, alice.getUserId(), "{\"role\":\"USER\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("USER"));
        mockMvc.perform(authed(get("/api/admin/users"), aliceToken)).andExpect(status().isForbidden());

        // log 只有 id 與角色，沒有 email
        assertThat(output.getAll())
                .contains("Admin " + admin.getUserId() + " changed user " + alice.getUserId() + " role USER -> ADMIN")
                .contains("Admin " + admin.getUserId() + " changed user " + alice.getUserId() + " role ADMIN -> USER")
                .doesNotContain("alice@example.com");
    }

    @Test
    void adminCannotChangeOwnRole() throws Exception {
        changeRole(adminToken, admin.getUserId(), "{\"role\":\"USER\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("不能變更自己的權限")));

        assertThat(roleOf(admin)).isEqualTo(Role.ADMIN);
    }

    @Test
    void lastAdminCannotBeDemoted() {
        // 模擬另一位管理員 (admin2) 的請求已通過權限檢查，但在它取得鎖之前，自己已被降級：
        // 資料庫只剩 admin 一位管理員，此時把 admin 降級會讓系統沒有任何管理員 → 409
        User admin2 = fixtures.saveUser("admin2@example.com", Role.ADMIN);
        User staleAdmin2 = userRepository.findById(admin2.getUserId()).orElseThrow();
        admin2.setRole(Role.USER);
        userRepository.save(admin2);

        assertThatThrownBy(() -> adminUserService.changeRole(staleAdmin2, admin.getUserId(), Role.USER))
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> {
                    assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(e.getReason()).contains("至少需保留一位管理員");
                });
        assertThat(roleOf(admin)).isEqualTo(Role.ADMIN);
        assertThat(adminCount()).isEqualTo(1);
    }

    @Test
    void adminsDemotingEachOtherAtTheSameTimeLeaveOneAdmin() throws Exception {
        User admin2 = fixtures.saveUser("admin2@example.com", Role.ADMIN);
        String admin2Token = fixtures.tokenFor(admin2);

        CountDownLatch start = new CountDownLatch(1);
        Callable<Integer> adminDemotesAdmin2 = () -> {
            start.await();
            return changeRole(adminToken, admin2.getUserId(), "{\"role\":\"USER\"}").andReturn().getResponse().getStatus();
        };
        Callable<Integer> admin2DemotesAdmin = () -> {
            start.await();
            return changeRole(admin2Token, admin.getUserId(), "{\"role\":\"USER\"}").andReturn().getResponse().getStatus();
        };
        ExecutorService pool = Executors.newFixedThreadPool(2);
        List<Integer> statuses = new ArrayList<>();
        try {
            List<Future<Integer>> results = List.of(pool.submit(adminDemotesAdmin2), pool.submit(admin2DemotesAdmin));
            start.countDown();
            for (Future<Integer> result : results) {
                statuses.add(result.get());
            }
        } finally {
            pool.shutdownNow();
        }

        // 只有一個成功；另一個看到最新資料後被擋下：409 (最後一位管理員) 或 403 (請求開始時自己已被降級)
        assertThat(statuses).containsOnlyOnce(200);
        assertThat(statuses).anyMatch(s -> s == 409 || s == 403);
        assertThat(adminCount()).isEqualTo(1);
    }

    @Test
    void unknownUserInvalidRoleAndNoOpChanges() throws Exception {
        changeRole(adminToken, 999_999, "{\"role\":\"ADMIN\"}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("找不到此會員。"));
        changeRole(adminToken, bob.getUserId(), "{\"role\":\"OWNER\"}").andExpect(status().isBadRequest());
        changeRole(adminToken, bob.getUserId(), "{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("請選擇角色。"));
        changeRole(adminToken, bob.getUserId(), "{\"role\":\"USER\"}") // 已是一般會員：不變更
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("USER"));
        changeRole(adminToken, pending.getUserId(), "{\"role\":\"ADMIN\"}").andExpect(status().isOk());

        assertThat(roleOf(bob)).isEqualTo(Role.USER);
    }
}
