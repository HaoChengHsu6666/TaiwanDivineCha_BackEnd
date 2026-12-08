package com.chrishsu.taiwanDivineCha.service.impl;

import com.chrishsu.taiwanDivineCha.constant.InventoryReason;
import com.chrishsu.taiwanDivineCha.model.InventoryMovement;
import com.chrishsu.taiwanDivineCha.model.ProductVariant;
import com.chrishsu.taiwanDivineCha.repository.InventoryMovementRepository;
import com.chrishsu.taiwanDivineCha.repository.ProductVariantRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;

/**
 * 庫存的唯一入口：每次增減都是一條條件式 UPDATE，並在同一交易寫入一筆 inventory_movements。
 * 所以規格的 stock 永遠等於它所有異動 delta 的總和 (InventoryLedgerTest 檢查)。
 * <p>
 * 方法都要求呼叫端已經開啟交易 ({@link Propagation#MANDATORY})：扣庫存與建立訂單 / 變更狀態必須一起成功或一起回滾。
 * 同一交易要動多個規格時，呼叫端須依規格 id 由小到大處理 (固定的上鎖順序)，避免兩筆交易互相等待造成死結。
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class InventoryService {

    private final ProductVariantRepository variantRepository;
    private final InventoryMovementRepository movementRepository;
    private final com.chrishsu.taiwanDivineCha.cache.TransactionalCaches caches;

    /**
     * 下單扣庫存。庫存不足 → 409 (呼叫端的交易會整筆回滾，之前扣過的規格也會還原)。
     */
    public void deductForOrder(ProductVariant variant, int quantity, String orderNumber, Integer actorUserId) {
        if (variantRepository.decreaseStock(variant.getId(), quantity, LocalDateTime.now()) == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "「" + displayName(variant) + "」庫存不足，請回購物車調整數量後再試。");
        }
        record(variant.getId(), -quantity, InventoryReason.ORDER, orderNumber, actorUserId, null);
    }

    /**
     * 取消訂單回補庫存 (reason 為 CANCEL 或 EXPIRY)。
     * @return 規格已不存在時為 false (只記 log，不中斷取消)
     */
    public boolean restoreForOrder(Long variantId, int quantity, InventoryReason reason, String orderNumber,
                                   Integer actorUserId) {
        if (variantRepository.increaseStock(variantId, quantity, LocalDateTime.now()) == 0) {
            return false;
        }
        record(variantId, quantity, reason, orderNumber, actorUserId, null);
        return true;
    }

    /**
     * 後台入庫 / 盤點調整。調整後小於 0 → 409。
     * @return 調整後的庫存
     */
    public int adjust(ProductVariant variant, int delta, Integer actorUserId, String note) {
        if (delta == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "調整數量不可為 0。");
        }
        if (variantRepository.adjustStock(variant.getId(), delta, LocalDateTime.now()) == 0) {
            int current = variantRepository.currentStock(variant.getId()).orElse(0);
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "庫存不足以扣除 " + Math.abs(delta) + " 件 (目前 " + current + " 件)。");
        }
        return record(variant.getId(), delta, InventoryReason.ADMIN_ADJUST, null, actorUserId, note);
    }

    /** 新增規格時的期初庫存 (stock 已隨規格寫入，這裡只補一筆帳)。庫存為 0 時不記。 */
    public void recordInitial(ProductVariant variant, Integer actorUserId) {
        if (variant.getStock() != null && variant.getStock() > 0) {
            record(variant.getId(), variant.getStock(), InventoryReason.INITIAL, null, actorUserId, null);
        }
    }

    private int record(Long variantId, int delta, InventoryReason reason, String orderNumber, Integer actorUserId,
                       String note) {
        // 剛 UPDATE 過的列在交易結束前被我們鎖著，這裡讀到的就是這次異動後的值
        int stockAfter = variantRepository.currentStock(variantId).orElseThrow();
        InventoryMovement movement = new InventoryMovement();
        movement.setVariant(variantRepository.getReferenceById(variantId));
        movement.setDelta(delta);
        movement.setStockAfter(stockAfter);
        movement.setReason(reason);
        movement.setOrderNumber(orderNumber);
        movement.setActorUserId(actorUserId);
        movement.setNote(note);
        movementRepository.save(movement);
        // 庫存用批次 UPDATE (不觸發實體監聽)：在這裡清除前台商品目錄快取 (交易提交後；回滾則不清)
        caches.invalidateAfterCommit(com.chrishsu.taiwanDivineCha.cache.CacheNames.PRODUCTS);
        log.debug("Variant {} stock {}{} -> {} ({}{})", variantId, delta > 0 ? "+" : "", delta, stockAfter, reason,
                orderNumber == null ? "" : " " + orderNumber);
        return stockAfter;
    }

    /** 錯誤訊息用：「商品名稱（規格）」。 */
    static String displayName(ProductVariant variant) {
        return variant.getProduct().getName() + "（" + variant.getLabel() + "）";
    }
}
