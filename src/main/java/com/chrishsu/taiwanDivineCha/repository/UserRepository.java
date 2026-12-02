package com.chrishsu.taiwanDivineCha.repository;

import com.chrishsu.taiwanDivineCha.constant.Role;
import com.chrishsu.taiwanDivineCha.model.User;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository // 可選，但建議加上以明確其角色
public interface UserRepository extends JpaRepository<User, Integer>, JpaSpecificationExecutor<User> {

    // 根據 email 查找用戶，AuthServiceImpl 中有用到
    Optional<User> findByEmail(String email);

    /** 初始管理員比對用 (INITIAL_ADMIN_EMAIL 不分大小寫)。 */
    Optional<User> findByEmailIgnoreCase(String email);

    long countByRole(Role role);

    // 根據 resetPasswordToken 查找用戶，AuthServiceImpl 中有用到
    Optional<User> findByResetPasswordToken(String resetPasswordToken);

    boolean existsByEmail(String email);

    Optional<User> findByEmailVerificationToken(String emailVerificationToken);

    /**
     * 後台變更權限用：鎖住某角色的所有會員列 (SELECT ... FOR UPDATE，依 id 排序以免死結)。
     * 兩位管理員同時互相降級時，後到的請求會等前一筆提交後再檢查，才不會把管理員降到一個都不剩。
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.role = :role order by u.userId")
    List<User> findByRoleForUpdate(@Param("role") Role role);
}
