package com.chrishsu.taiwanDivineCha.constant;

import java.util.regex.Pattern;

/**
 * 密碼規則的唯一來源 (後端)：設定 / 重設密碼時使用，登入時不檢查 (只比對雜湊)。
 * 前端對應檔：TaiwanDivineCha_FrontEnd/src/app/core/validators/password-policy.ts，修改時兩邊必須同步。
 *
 * 規則：8–64 個字元，需同時包含小寫、大寫英文字母、數字及特殊符號 @$!%*?&，且不可含其他字元。
 * 上限 64：BCrypt 只使用前 72 bytes，允許的字元皆為 ASCII，因此 64 字元不會被截斷。
 */
public final class PasswordPolicy {

    public static final int MIN_LENGTH = 8;
    public static final int MAX_LENGTH = 64;

    /** 編譯期常數，可直接用於 {@code @Pattern(regexp = ...)}。 */
    public static final String REGEX =
            "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[@$!%*?&])[A-Za-z\\d@$!%*?&]{" + MIN_LENGTH + "," + MAX_LENGTH + "}$";

    public static final String MESSAGE =
            "密碼需為 " + MIN_LENGTH + "–" + MAX_LENGTH + " 個字元，並包含大寫、小寫英文字母、數字及特殊符號 (@$!%*?&)，且不可含其他字元。";

    private static final Pattern PATTERN = Pattern.compile(REGEX);

    private PasswordPolicy() {
    }

    public static boolean isValid(String password) {
        return password != null && PATTERN.matcher(password).matches();
    }
}
