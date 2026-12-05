package com.chrishsu.taiwanDivineCha.logistics;

import com.chrishsu.taiwanDivineCha.model.Order;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

/** 收到的物流狀態通知 (表 logistics_events，V3)。(provider, logistics_id, rtn_code) 唯一 → 重送只處理一次。 */
@Getter
@Setter
@Entity
@Table(name = "logistics_events")
public class LogisticsEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private Order order;

    @Column(name = "provider", nullable = false, length = 20)
    private String provider;

    @Column(name = "logistics_id", nullable = false, length = 30)
    private String logisticsId;

    @Column(name = "rtn_code", nullable = false, length = 20)
    private String rtnCode;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "event_type", nullable = false, length = 20)
    private LogisticsEventType eventType;

    @Column(name = "rtn_msg", length = 200)
    private String rtnMsg;

    @Column(name = "received_at", nullable = false)
    private LocalDateTime receivedAt;
}
