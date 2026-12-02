package com.chrishsu.taiwanDivineCha.bootstrap;

import com.chrishsu.taiwanDivineCha.constant.Role;
import com.chrishsu.taiwanDivineCha.model.User;
import com.chrishsu.taiwanDivineCha.repository.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * 啟動時檢查 {@code INITIAL_ADMIN_EMAIL}：帳號已存在且已驗證、而系統還沒有管理員 → 升級為 ADMIN。
 * 帳號還不存在或尚未驗證時，等到完成 Email 驗證那一刻 (AuthServiceImpl) 再升級。規則見 {@link InitialAdminPolicy}。
 */
@Slf4j
@Component
@Order(2)
public class InitialAdminRunner implements ApplicationRunner {

  private final InitialAdminPolicy policy;
  private final UserRepository userRepository;

  public InitialAdminRunner(InitialAdminPolicy policy, UserRepository userRepository) {
    this.policy = policy;
    this.userRepository = userRepository;
  }

  @Override
  @Transactional
  public void run(ApplicationArguments args) {
    if (!policy.isConfigured()) {
      return;
    }
    if (userRepository.countByRole(Role.ADMIN) > 0) {
      log.debug("Initial admin email configured, but an admin already exists; nothing to do");
      return;
    }
    Optional<User> user = userRepository.findByEmailIgnoreCase(policy.configuredEmail());
    if (user.isEmpty()) {
      log.info("Initial admin email configured; no account yet. It becomes ADMIN once registered and verified");
      return;
    }
    if (!policy.promoteIfEligible(user.get())) {
      log.info("Initial admin email configured; user {} becomes ADMIN once the email is verified",
          user.get().getUserId());
      return;
    }
    userRepository.save(user.get());
  }
}
