package com.chrishsu.taiwanDivineCha.constant;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/** 密碼規則：8–64 字元，大寫 + 小寫 + 數字 + 特殊符號 (@$!%*?&)，不可含其他字元。前端 password-policy.ts 需與此一致。 */
class PasswordPolicyTest {

    private static final String MAX_LENGTH_PASSWORD = "Aa1!" + "a".repeat(PasswordPolicy.MAX_LENGTH - 4);

    @ParameterizedTest
    @ValueSource(strings = {
            "Passw0rd!",   // 一般情況
            "Aa1@aaaa",    // 剛好 8 字元
            "zZ9$%*?&",    // 各種允許的特殊符號
    })
    void acceptsValidPasswords(String password) {
        assertThat(PasswordPolicy.isValid(password)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Aa1!aaa",     // 7 字元：太短 (舊 DTO 的 @Size(min = 6) 會放行)
            "Ab1!xy",      // 6 字元
            "password1!",  // 缺大寫
            "PASSWORD1!",  // 缺小寫
            "Password!!",  // 缺數字
            "Password11",  // 缺特殊符號
            "Passw0rd#",   // # 不在允許的特殊符號內
            "Pass w0rd!",  // 含空白
            "Passw0rd!密碼", // 含非 ASCII
    })
    void rejectsInvalidPasswords(String password) {
        assertThat(PasswordPolicy.isValid(password)).isFalse();
    }

    @ParameterizedTest
    @NullAndEmptySource
    void rejectsNullAndEmpty(String password) {
        assertThat(PasswordPolicy.isValid(password)).isFalse();
    }

    @org.junit.jupiter.api.Test
    void enforcesMaxLength() {
        assertThat(MAX_LENGTH_PASSWORD).hasSize(64);
        assertThat(PasswordPolicy.isValid(MAX_LENGTH_PASSWORD)).isTrue();
        assertThat(PasswordPolicy.isValid(MAX_LENGTH_PASSWORD + "a")).isFalse(); // 65 字元
    }
}
