package com.chrishsu.taiwanDivineCha.service.impl;

import com.chrishsu.taiwanDivineCha.constant.Role;
import com.chrishsu.taiwanDivineCha.dto.PageResponse;
import com.chrishsu.taiwanDivineCha.dto.admin.AdminUserDto;
import com.chrishsu.taiwanDivineCha.model.User;
import com.chrishsu.taiwanDivineCha.repository.UserRepository;
import com.chrishsu.taiwanDivineCha.service.AdminUserService;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminUserServiceImpl implements AdminUserService {

    private static final int MAX_PAGE_SIZE = 100;

    private final UserRepository userRepository;

    @Override
    @Transactional(readOnly = true)
    public PageResponse<AdminUserDto> search(String keyword, Role role, int page, int size, User actor) {
        Specification<User> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (role != null) {
                predicates.add(cb.equal(root.get("role"), role));
            }
            if (keyword != null && !keyword.isBlank()) {
                String pattern = "%" + escapeLike(keyword.trim().toLowerCase()) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("email")), pattern, '\\'),
                        cb.like(cb.lower(root.get("name")), pattern, '\\')));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        PageRequest pageRequest = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                Sort.by(Sort.Order.desc("createdDate"), Sort.Order.desc("userId")));
        return PageResponse.of(userRepository.findAll(spec, pageRequest), user -> toDto(user, actor));
    }

    @Override
    @Transactional
    public AdminUserDto changeRole(User actor, Integer targetUserId, Role newRole) {
        if (Objects.equals(actor.getUserId(), targetUserId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "不能變更自己的權限 (避免把自己鎖在後台之外)，請由其他管理員操作。");
        }

        // 先鎖住所有管理員列，再讀取與檢查：同時發生的權限變更會依序執行，檢查用的永遠是最新資料
        List<User> admins = userRepository.findByRoleForUpdate(Role.ADMIN);
        User target = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "找不到此會員。"));

        Role oldRole = target.getRole();
        if (oldRole == newRole) {
            return toDto(target, actor); // 已是該角色，不需變更
        }
        if (oldRole == Role.ADMIN && newRole == Role.USER
                && admins.stream().noneMatch(admin -> !admin.getUserId().equals(targetUserId))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "至少需保留一位管理員，無法將最後一位管理員降為一般會員。");
        }
        if (admins.stream().noneMatch(admin -> admin.getUserId().equals(actor.getUserId()))) {
            // 例如兩位管理員同時操作，執行者剛被另一位降級
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "您已不是管理員，無法變更會員權限。");
        }

        target.setRole(newRole);
        User saved = userRepository.save(target);
        // 只記錄 id 與角色，不記 email 等個資
        log.info("Admin {} changed user {} role {} -> {}", actor.getUserId(), targetUserId, oldRole, newRole);
        return toDto(saved, actor);
    }

    private static AdminUserDto toDto(User user, User actor) {
        AdminUserDto dto = new AdminUserDto();
        dto.setUserId(user.getUserId());
        dto.setEmail(user.getEmail());
        dto.setName(user.getName());
        dto.setMobile(user.getMobile());
        dto.setRole(user.getRole());
        dto.setIsEmailVerified(Boolean.TRUE.equals(user.getIsEmailVerified()));
        dto.setCreatedDate(user.getCreatedDate());
        dto.setSelf(actor != null && Objects.equals(actor.getUserId(), user.getUserId()));
        return dto;
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
