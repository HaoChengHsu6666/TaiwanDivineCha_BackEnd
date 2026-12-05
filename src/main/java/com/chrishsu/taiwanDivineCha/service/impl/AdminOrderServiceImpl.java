package com.chrishsu.taiwanDivineCha.service.impl;

import com.chrishsu.taiwanDivineCha.constant.DeliveryMethod;
import com.chrishsu.taiwanDivineCha.constant.OrderStatus;
import com.chrishsu.taiwanDivineCha.dto.PageResponse;
import com.chrishsu.taiwanDivineCha.dto.admin.AdminOrderDetailDto;
import com.chrishsu.taiwanDivineCha.dto.admin.AdminOrderSummaryDto;
import com.chrishsu.taiwanDivineCha.dto.admin.OrderActionRequest;
import com.chrishsu.taiwanDivineCha.mapper.OrderMapper;
import com.chrishsu.taiwanDivineCha.model.Order;
import com.chrishsu.taiwanDivineCha.model.User;
import com.chrishsu.taiwanDivineCha.repository.OrderRepository;
import com.chrishsu.taiwanDivineCha.repository.OrderStatusHistoryRepository;
import com.chrishsu.taiwanDivineCha.service.AdminOrderService;
import com.chrishsu.taiwanDivineCha.service.OrderActor;
import com.chrishsu.taiwanDivineCha.service.OrderStatusService;
import com.chrishsu.taiwanDivineCha.util.OrderTransitions;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class AdminOrderServiceImpl implements AdminOrderService {

    private static final int MAX_PAGE_SIZE = 100;

    private final OrderRepository orderRepository;
    private final OrderStatusHistoryRepository historyRepository;
    private final OrderStatusService orderStatusService;
    private final OrderMapper orderMapper;
    private final com.chrishsu.taiwanDivineCha.payment.EcpayPaymentService paymentService;
    private final com.chrishsu.taiwanDivineCha.logistics.LogisticsEventRepository logisticsEventRepository;

    @Override
    @Transactional(readOnly = true)
    public PageResponse<AdminOrderSummaryDto> search(OrderStatus status, DeliveryMethod deliveryMethod, String keyword,
                                                     LocalDate from, LocalDate to, int page, int size) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "開始日期不可晚於結束日期。");
        }
        PageRequest pageRequest = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                Sort.by(Sort.Order.desc("createdDate"), Sort.Order.desc("orderId")));
        return PageResponse.of(
                orderRepository.findAll(buildFilter(status, deliveryMethod, keyword, from, to), pageRequest),
                orderMapper::toSummary);
    }

    @Override
    @Transactional(readOnly = true)
    public AdminOrderDetailDto getDetail(String orderNumber) {
        Order order = orderRepository.findByOrderNumber(orderNumber)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "找不到這筆訂單。"));
        return toDetail(order);
    }

    @Override
    @Transactional
    public AdminOrderDetailDto applyAction(String orderNumber, OrderActionRequest request, User admin) {
        Order order = orderStatusService.apply(orderNumber, request.getAction(), request.getTrackingNumber(),
                request.getNote(), OrderActor.admin(admin));
        return toDetail(order);
    }

    private AdminOrderDetailDto toDetail(Order order) {
        AdminOrderDetailDto dto = new AdminOrderDetailDto();
        dto.setOrder(orderMapper.toDto(order));
        User member = order.getUser();
        dto.setMemberId(member.getUserId());
        dto.setMemberEmail(member.getEmail());
        dto.setMemberName(member.getName());
        // 查詢前會自動 flush，剛寫入的異動紀錄也會包含在內
        dto.setHistory(historyRepository.findByOrderOrderByHistoryIdAsc(order).stream()
                .map(orderMapper::toHistoryDto)
                .toList());
        dto.setAllowedActions(OrderTransitions.allowedActions(order.getDeliveryMethod(), order.getStatus()).stream()
                .filter(action -> OrderTransitions.adminMayApply(order.getPaymentMethod(), action))
                .toList());
        dto.setPayments(paymentService.transactionsOf(order));
        dto.setLogisticsEvents(logisticsEventRepository.findByOrderOrderByIdAsc(order).stream()
                .map(e -> new AdminOrderDetailDto.LogisticsEventDto(e.getEventType().name(),
                        e.getEventType().getLabel(), e.getRtnCode(), e.getRtnMsg(), e.getReceivedAt()))
                .toList());
        return dto;
    }

    private static Specification<Order> buildFilter(OrderStatus status, DeliveryMethod deliveryMethod, String keyword,
                                                    LocalDate from, LocalDate to) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (deliveryMethod != null) {
                predicates.add(cb.equal(root.get("deliveryMethod"), deliveryMethod));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.<LocalDateTime>get("createdDate"), from.atStartOfDay()));
            }
            if (to != null) {
                predicates.add(cb.lessThan(root.<LocalDateTime>get("createdDate"), to.plusDays(1).atStartOfDay()));
            }
            if (keyword != null && !keyword.isBlank()) {
                String pattern = "%" + escapeLike(keyword.trim()) + "%";
                predicates.add(cb.or(
                        cb.like(root.get("orderNumber"), pattern, '\\'),
                        cb.like(root.get("recipientName"), pattern, '\\'),
                        cb.like(root.get("recipientPhone"), pattern, '\\')));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    /** 讓使用者輸入的 % 與 _ 視為一般字元。 */
    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
