package com.chrishsu.taiwanDivineCha.service.impl;

import com.chrishsu.taiwanDivineCha.bootstrap.InitialAdminPolicy;
import com.chrishsu.taiwanDivineCha.constant.PasswordPolicy;
import com.chrishsu.taiwanDivineCha.model.User;
import com.chrishsu.taiwanDivineCha.service.AuthService; // 引入介面
import com.chrishsu.taiwanDivineCha.service.EmailService;
import com.chrishsu.taiwanDivineCha.repository.UserRepository;
import com.chrishsu.taiwanDivineCha.dto.UserDto; // 用於返回用戶信息
import com.chrishsu.taiwanDivineCha.dto.RegisterRequest;
import com.chrishsu.taiwanDivineCha.dto.UserProfileDto; // 引入 UserProfileDto
import com.chrishsu.taiwanDivineCha.exception.InvalidTokenException; // 自定義異常
import com.chrishsu.taiwanDivineCha.exception.UserAlreadyExistsException; // 自定義異常

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.UsernameNotFoundException; // 引入 UsernameNotFoundException
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.data.redis.core.StringRedisTemplate; // 引入 RedisTemplate
import java.time.Duration; // 用於設置 Redis 鍵的過期時間

import java.time.LocalDateTime;
import java.time.LocalDate; // 引入 LocalDate
import java.util.UUID;
import java.util.Optional;
import java.util.HashMap;
import java.util.Map;
import java.security.SecureRandom;
import java.util.Random;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import javax.imageio.ImageIO; // 確保導入這個

@Slf4j
@Service
public class AuthServiceImpl implements AuthService {

  private final UserRepository userRepository;
  private final EmailService emailService; // 假設您有 EmailService
  private final PasswordEncoder passwordEncoder; // 假設您有配置 PasswordEncoder
  private final StringRedisTemplate redisTemplate; // 注入 RedisTemplate
  private final InitialAdminPolicy initialAdminPolicy;

  @Value("${app.frontend.resetPasswordUrl}")
  private String frontendResetPasswordUrl;

  // 驗證碼相關常量
  private static final int CAPTCHA_WIDTH = 120;
  private static final int CAPTCHA_HEIGHT = 40;
  private static final int CAPTCHA_LENGTH = 4; // 驗證碼長度
  // 驗證碼字符集，排除容易混淆的 '0', 'O', '1', 'I', 'l'
  private static final String CAPTCHA_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
  private static final long CAPTCHA_EXPIRATION_MINUTES = 5; // 驗證碼有效期 5 分鐘

  // Email 驗證連結有效期，以及重寄驗證信的冷卻時間 (避免被拿來大量寄信)
  static final Duration EMAIL_VERIFICATION_VALIDITY = Duration.ofHours(24);
  static final Duration PASSWORD_RESET_VALIDITY = Duration.ofMinutes(10);
  /** 驗證信與重設密碼信共用的重寄冷卻時間：冷卻中仍回應成功，但不再寄信，避免被拿來大量寄信。 */
  static final Duration EMAIL_RESEND_COOLDOWN = Duration.ofSeconds(60);

  public AuthServiceImpl(UserRepository userRepository, EmailService emailService,
                         PasswordEncoder passwordEncoder, StringRedisTemplate redisTemplate, // 注入 RedisTemplate
                         InitialAdminPolicy initialAdminPolicy) {
    this.initialAdminPolicy = initialAdminPolicy;
    this.userRepository = userRepository;
    this.emailService = emailService;
    this.passwordEncoder = passwordEncoder;
    this.redisTemplate = redisTemplate; // 初始化 RedisTemplate
  }

  /**
   * 註冊新用戶
   * @param registerRequest 包含 email 的註冊請求 (密碼將在後續設定)
   * @return 註冊成功的用戶信息 DTO
   */
  @Override
  @Transactional
  public UserDto registerUser(RegisterRequest registerRequest) {
    Optional<User> existing = userRepository.findByEmail(registerRequest.getEmail());
    if (existing.isPresent()) {
      User user = existing.get();
      if (Boolean.TRUE.equals(user.getIsEmailVerified())) {
        throw new UserAlreadyExistsException("Email is already registered.");
      }
      // 已註冊但尚未驗證 (例如驗證信過期或遺失)：重新寄送驗證信，避免帳號永久卡住
      issueEmailVerification(user);
      return new UserDto(user.getUserId(), user.getEmail());
    }

    User newUser = new User();
    newUser.setEmail(registerRequest.getEmail());
    newUser.setIsEmailVerified(false); // 新註冊用戶預設為未驗證
    User savedUser = issueEmailVerification(newUser);
    return new UserDto(savedUser.getUserId(), savedUser.getEmail());
  }

  /**
   * token 到期時間 = 寄出時間 + 有效期，因此可反推上次寄信時間；距今未滿冷卻時間則視為冷卻中。
   */
  private static boolean withinResendCooldown(LocalDateTime currentExpiry, Duration validity, LocalDateTime now) {
    if (currentExpiry == null) {
      return false;
    }
    LocalDateTime lastSentAt = currentExpiry.minus(validity);
    return lastSentAt.isAfter(now.minus(EMAIL_RESEND_COOLDOWN));
  }

  /**
   * 產生新的 Email 驗證 token (24 小時有效，舊連結隨即失效) 並寄出「驗證 Email 並設定密碼」信。
   * 若距離上次寄送未滿冷卻時間則不重寄 (呼叫端仍回應成功，避免洩露資訊或被濫用寄信)。
   * @return 儲存後的使用者
   */
  private User issueEmailVerification(User user) {
    LocalDateTime now = LocalDateTime.now();
    if (withinResendCooldown(user.getEmailVerificationTokenExpiry(), EMAIL_VERIFICATION_VALIDITY, now)) {
      log.info("Verification email for user {} not resent: within resend cooldown", user.getUserId());
      return user;
    }

    String token = UUID.randomUUID().toString();
    user.setEmailVerificationToken(token);
    user.setEmailVerificationTokenExpiry(now.plus(EMAIL_VERIFICATION_VALIDITY));
    User savedUser = userRepository.save(user);

    emailService.sendEmailVerificationAndSetPasswordEmail(savedUser.getEmail(), frontendResetPasswordUrl + token);
    log.info("Verification email issued for user {}", savedUser.getUserId());
    return savedUser;
  }

  /**
   * 忘記密碼請求 - 生成 token 並發送郵件
   * @param email 用戶郵箱
   */
  @Override
  @Transactional
  public void createPasswordResetTokenForUser(String email) {
    Optional<User> userOptional = userRepository.findByEmail(email);

    if (userOptional.isEmpty()) {
      // 為了安全，即使找不到用戶，也返回成功訊息，避免洩露用戶是否存在
      log.info("Forgot password requested for an unknown email");
      return; // 不拋出異常，假裝成功
    }

    User user = userOptional.get();

    // 尚未驗證的帳號 (例如驗證信已過期)：改寄新的「驗證 Email 並設定密碼」信，
    // 使用者在同一個 reset-password 頁面設定密碼即完成驗證
    if (!Boolean.TRUE.equals(user.getIsEmailVerified())) {
      issueEmailVerification(user);
      return;
    }

    LocalDateTime now = LocalDateTime.now();
    if (withinResendCooldown(user.getResetPasswordExpires(), PASSWORD_RESET_VALIDITY, now)) {
      log.info("Password reset email for user {} not resent: within resend cooldown", user.getUserId());
      return;
    }

    String token = UUID.randomUUID().toString(); // 生成 UUID 作為令牌
    user.setResetPasswordToken(token);
    user.setResetPasswordExpires(now.plus(PASSWORD_RESET_VALIDITY)); // 設定令牌有效期， 10分鐘
    userRepository.save(user);

    // 構建重設連結 (這個連結現在用於「忘記密碼」和「首次設定密碼」)
    String resetLink = frontendResetPasswordUrl + token;
    emailService.sendResetPasswordEmail(user.getEmail(), resetLink);
    log.info("Password reset email issued for user {}", user.getUserId());

  }

  /**
   * 重設密碼 - 驗證 token 並更新密碼
   * 此方法也用於新用戶初次設定密碼
   * @param token 重設密碼令牌
   * @param newPassword 新密碼
   */
  @Override
  @Transactional
  public void resetPassword(String token, String newPassword) {
    // 先檢查密碼規則 (與 ResetPasswordRequest 的 @Pattern 相同，作為二次防線)；
    // 在動到 token 之前就擋下，無效輸入不會改變使用者狀態
    if (!PasswordPolicy.isValid(newPassword)) {
      throw new IllegalArgumentException(PasswordPolicy.MESSAGE);
    }

    // 嘗試查找 email_verification_token
    Optional<User> userByEmailVerificationToken = userRepository.findByEmailVerificationToken(token);

    // 嘗試查找 reset_password_token
    Optional<User> userByResetPasswordToken = userRepository.findByResetPasswordToken(token);

    User user;

    if (userByEmailVerificationToken.isPresent()) {
      user = userByEmailVerificationToken.get();

      // 檢查 Email 驗證 Token 是否過期
      if (user.getEmailVerificationTokenExpiry() == null || user.getEmailVerificationTokenExpiry().isBefore(LocalDateTime.now())) {
        throw new InvalidTokenException("驗證連結已過期，請使用「忘記密碼」重新寄送。");
      }
      // 驗證成功後，標記 Email 為已驗證
      user.setIsEmailVerified(true);
      // 清空 email_verification_token
      user.setEmailVerificationToken(null);
      user.setEmailVerificationTokenExpiry(null);
      // INITIAL_ADMIN_EMAIL 的帳號在完成驗證時自動成為第一位管理員 (系統尚無管理員時)
      initialAdminPolicy.promoteIfEligible(user);

    } else if (userByResetPasswordToken.isPresent()) {
      user = userByResetPasswordToken.get();

      // 檢查重設密碼 Token 是否過期
      if (user.getResetPasswordExpires() == null || user.getResetPasswordExpires().isBefore(LocalDateTime.now())) {
        throw new InvalidTokenException("重設密碼連結已過期，請使用「忘記密碼」重新申請。");
      }
      // 清空 reset_password_token
      user.setResetPasswordToken(null);
      user.setResetPasswordExpires(null);

    } else {
      log.info("Reset password attempted with an unknown token");
      // 如果兩種 Token 都找不到對應的用戶，則拋出無效 Token 異常
      throw new InvalidTokenException("連結無效或已使用過，請使用「忘記密碼」重新申請。");
    }

    // 加密新密碼並保存用戶信息
    user.setPassword(passwordEncoder.encode(newPassword));
    userRepository.save(user);
  }

  /**
   * 驗證重設密碼 token 是否有效且未過期
   * @param token 重設密碼令牌
   * @return 如果 token 有效且未過期則返回 true，否則返回 false
   */
  @Override
  @Transactional(readOnly = true)
  public boolean validateResetPasswordToken(String token) {
    if (token == null || token.trim().isEmpty()) {
      return false;
    }
    return userRepository.findByResetPasswordToken(token)
            .map(user -> user.getResetPasswordExpires() != null && user.getResetPasswordExpires().isAfter(LocalDateTime.now()))
            .orElse(false);
  }

  // --- 驗證碼相關方法 ---

  /**
   * 生成驗證碼圖片（Base64 編碼）並儲存驗證碼到 Redis
   * @return Map 包含 "captchaId" (唯一標識符) 和 "base64Image" (圖片數據)
   */
  @Override
  public Map<String, String> generateCaptcha() {
    // 1. 生成隨機驗證碼字符串
    String captchaText = generateRandomCaptchaText(CAPTCHA_LENGTH);

    // 2. 生成唯一的驗證碼 ID
    String captchaId = UUID.randomUUID().toString();

    // 3. 將驗證碼存儲到 Redis，設置過期時間
    // Key: "captcha:id" Value: captchaText
    redisTemplate.opsForValue().set("captcha:" + captchaId, captchaText, Duration.ofMinutes(CAPTCHA_EXPIRATION_MINUTES));

    // 4. 將驗證碼字符串繪製成圖片並轉換為 Base64
    String base64Image = generateCaptchaImage(captchaText);

    Map<String, String> result = new HashMap<>();
    result.put("captchaId", captchaId);
    result.put("base64Image", base64Image);
    return result;
  }

  /**
   * 驗證用戶輸入的驗證碼
   * @param captchaId 儲存在 Redis 中的驗證碼 ID
   * @param userInputCaptcha 用戶輸入的驗證碼
   * @return true 如果驗證碼匹配且未過期，false 否則
   */
  @Override
  public boolean validateCaptcha(String captchaId, String userInputCaptcha) {
    // 獲取儲存的驗證碼
    String storedCaptcha = redisTemplate.opsForValue().get("captcha:" + captchaId);

    if (storedCaptcha == null) {
      // 驗證碼不存在或已過期
      log.debug("Captcha not found or expired");
      return false;
    }

    // 驗證通過後從 Redis 中刪除驗證碼，防止重用
    redisTemplate.delete("captcha:" + captchaId);


    // 比較時忽略大小寫，提高用戶體驗
    boolean isValid = storedCaptcha.equalsIgnoreCase(userInputCaptcha);
    if (!isValid) {
      log.debug("Captcha mismatch");
    }
    return isValid;
  }

  // 輔助方法：生成隨機驗證碼字符串
  private String generateRandomCaptchaText(int length) {
    StringBuilder captcha = new StringBuilder();
    Random rnd = new SecureRandom(); // 驗證碼內容需不可預測
    for (int i = 0; i < length; i++) {
      captcha.append(CAPTCHA_CHARS.charAt(rnd.nextInt(CAPTCHA_CHARS.length())));
    }
    return captcha.toString();
  }

  // 輔助方法：將驗證碼字符串繪製成圖片並 Base64 編碼
  private String generateCaptchaImage(String captchaText) {
    BufferedImage image = new BufferedImage(CAPTCHA_WIDTH, CAPTCHA_HEIGHT, BufferedImage.TYPE_INT_RGB);
    Graphics2D g2d = image.createGraphics();
    Random rand = new Random();

    // 填充背景
    g2d.setColor(Color.WHITE);
    g2d.fillRect(0, 0, CAPTCHA_WIDTH, CAPTCHA_HEIGHT);

    // 設置字體
    g2d.setFont(new Font("Arial", Font.BOLD, 30));

    // 繪製扭曲的驗證碼文字
    for (int i = 0; i < captchaText.length(); i++) {
      g2d.setColor(new Color(rand.nextInt(200), rand.nextInt(200), rand.nextInt(200))); // 隨機顏色
      // 簡單的扭曲效果，可以更複雜
      g2d.drawString(String.valueOf(captchaText.charAt(i)), (i * 25) + 5, rand.nextInt(10) + 30);
    }

    // 繪製干擾線
    for (int i = 0; i < 5; i++) {
      g2d.setColor(new Color(rand.nextInt(255), rand.nextInt(255), rand.nextInt(255), 100));
      g2d.drawLine(rand.nextInt(CAPTCHA_WIDTH), rand.nextInt(CAPTCHA_HEIGHT),
              rand.nextInt(CAPTCHA_WIDTH), rand.nextInt(CAPTCHA_HEIGHT));
    }

    g2d.dispose();

    // 將圖片轉換為 Base64 編碼的 PNG 字符串
    ByteArrayOutputStream baos = new ByteArrayOutputStream();
    try {
      ImageIO.write(image, "png", baos);
      String base64String = "data:image/png;base64," + Base64.getEncoder().encodeToString(baos.toByteArray());
      return base64String;
    } catch (IOException e) {
      log.error("Failed to encode captcha image", e);
      // 拋出一個運行時異常，讓 Spring 處理，或者返回一個錯誤標識
      throw new RuntimeException("Failed to generate captcha image.", e);
    }
  }

  /**
   * 檢查電子郵件是否已在數據庫中註冊。
   *
   * @param email 要檢查的電子郵件
   * @return 如果 Email 已存在則返回 true，否則返回 false
   */
  public boolean isEmailAlreadyRegistered(String email) {
    // 調用 UserRepository 檢查是否存在該 Email 的用戶
    // 假設 UserRepository 有一個 findByEmail(String email) 方法，
    // 並且如果找到則返回 User 實例，否則返回 null 或 Optional.empty()
    return userRepository.findByEmail(email).isPresent();
  }

  /**
   * 獲取用戶個人資料。
   * @param email 用戶郵箱
   * @return 用戶個人資料 DTO
   * @throws UsernameNotFoundException 如果找不到用戶
   */
  @Override
  @Transactional(readOnly = true)
  public UserProfileDto getUserProfile(String email) {
    User user = userRepository.findByEmail(email)
            .orElseThrow(() -> new UsernameNotFoundException("User not found with email: " + email));

    UserProfileDto userProfileDto = new UserProfileDto();
    userProfileDto.setEmail(user.getEmail());
    userProfileDto.setName(user.getName());
    userProfileDto.setMobile(user.getMobile());
    userProfileDto.setBirth(user.getBirth());
    userProfileDto.setIsProfileCompleted(user.getIsProfileCompleted());
    userProfileDto.setRole(user.getRole());
    return userProfileDto;
  }

  /**
   * 更新用戶個人資料。
   * @param email 用戶郵箱
   * @param userProfileDto 包含更新資料的 DTO
   * @return 更新後的用戶個人資料 DTO
   * @throws UsernameNotFoundException 如果找不到用戶
   */
  @Override
  @Transactional
  public UserProfileDto updateUserProfile(String email, UserProfileDto userProfileDto) {
    User user = userRepository.findByEmail(email)
            .orElseThrow(() -> new UsernameNotFoundException("User not found with email: " + email));

    // 姓名去除前後空白，空白字串視為未填
    String name = StringUtils.hasText(userProfileDto.getName()) ? userProfileDto.getName().trim() : null;
    user.setName(name);
    user.setMobile(userProfileDto.getMobile());
    user.setBirth(userProfileDto.getBirth());

    // isProfileCompleted 一律由伺服器依姓名判定，忽略用戶端送來的值
    user.setIsProfileCompleted(name != null);

    User updatedUser = userRepository.save(user);

    UserProfileDto updatedUserProfileDto = new UserProfileDto();
    updatedUserProfileDto.setEmail(updatedUser.getEmail());
    updatedUserProfileDto.setName(updatedUser.getName());
    updatedUserProfileDto.setMobile(updatedUser.getMobile());
    updatedUserProfileDto.setBirth(updatedUser.getBirth());
    updatedUserProfileDto.setIsProfileCompleted(updatedUser.getIsProfileCompleted());
    updatedUserProfileDto.setRole(updatedUser.getRole()); // 只回傳，不採用請求中的 role
    return updatedUserProfileDto;
  }
}
