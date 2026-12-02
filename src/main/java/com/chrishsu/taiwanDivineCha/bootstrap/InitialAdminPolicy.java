package com.chrishsu.taiwanDivineCha.bootstrap;

import com.chrishsu.taiwanDivineCha.constant.Role;
import com.chrishsu.taiwanDivineCha.model.User;
import com.chrishsu.taiwanDivineCha.repository.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Locale;

/**
 * 第一位管理員的自動設定 ({@code INITIAL_ADMIN_EMAIL})，取代部署後手動執行 {@code UPDATE users SET role='ADMIN'}。
 * <p>
 * 規則：該 email 的帳號<b>已完成 Email 驗證</b>，而且系統中<b>還沒有任何管理員</b>時才升級。
 * <ul>
 *   <li>只升級已驗證的帳號：驗證代表擁有該信箱，別人無法先搶註冊這個 email 取得權限。</li>
 *   <li>只在沒有管理員時：之後在後台把這個帳號降級會生效，不會在每次重啟時又被升回來。</li>
 * </ul>
 * 兩個時機會檢查：啟動時 ({@link InitialAdminRunner})，以及 Email 驗證完成時 (AuthServiceImpl.resetPassword)。
 * 日誌只記錄 userId，不記錄 email。
 */
@Slf4j
@Component
public class InitialAdminPolicy {

  private final UserRepository userRepository;
  private final String initialAdminEmail;

  public InitialAdminPolicy(UserRepository userRepository,
                            @Value("${app.initial-admin-email:}") String initialAdminEmail) {
    this.userRepository = userRepository;
    this.initialAdminEmail = normalize(initialAdminEmail);
  }

  public boolean isConfigured() {
    return !initialAdminEmail.isEmpty();
  }

  /** email 比對不分大小寫、忽略前後空白。 */
  public boolean matches(String email) {
    return isConfigured() && initialAdminEmail.equals(normalize(email));
  }

  /**
   * 符合條件時把 user 的角色設為 ADMIN (只修改物件，由呼叫端的交易儲存)。
   * @return 是否有升級
   */
  public boolean promoteIfEligible(User user) {
    if (user == null || !matches(user.getEmail())
        || !Boolean.TRUE.equals(user.getIsEmailVerified())
        || user.getRole() == Role.ADMIN
        || userRepository.countByRole(Role.ADMIN) > 0) {
      return false;
    }
    user.setRole(Role.ADMIN);
    log.info("Initial admin: promoted user {} to ADMIN", user.getUserId());
    return true;
  }

  String configuredEmail() {
    return initialAdminEmail;
  }

  private static String normalize(String email) {
    return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
  }
}
