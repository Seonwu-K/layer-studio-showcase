package com.layerstudio.backend.point.domain;

import com.layerstudio.backend.user.domain.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * 포인트 원장의 한 행. 잔액을 바꾸는 일 하나가 한 행이고, 한 번 쓴 행은 고치거나 지우지 않는다.
 *
 * `users.point`는 이 테이블 합계의 캐시다. 사용자마다 `SUM(delta) = users.point`가 성립해야 한다.
 * 스키마는 `V2__create_point_ledger.sql`, 기존 이력 백필은 `V3__BackfillPointLedger`에 있다.
 *
 * 수정 시각이 없는 append-only 테이블이라 {@code BaseTimeEntity}를 쓰지 않는다.
 */
@Entity
@EntityListeners(AuditingEntityListener.class)
@Table(
        name = "point_ledger",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_point_ledger_reason_ref",
                columnNames = {"reason", "ref_type", "ref_id"}),
        indexes = @Index(name = "idx_point_ledger_user_occurred_at", columnList = "user_id, occurred_at"))
public class PointLedgerEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    // 0은 기록하지 않는다(DB에도 check 제약이 있다). 보상이 0인 승인 같은 경우는 행을 만들지 않는다.
    @Column(nullable = false)
    private int delta;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private PointLedgerReason reason;

    @Enumerated(EnumType.STRING)
    @Column(name = "ref_type", length = 30)
    private PointLedgerRefType refType;

    @Column(name = "ref_id")
    private Long refId;

    // 포인트가 실제로 움직인 시각. 백필로 복원한 행은 created_at보다 과거다.
    @Column(name = "occurred_at", nullable = false)
    private LocalDateTime occurredAt;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected PointLedgerEntry() {
    }

    public PointLedgerEntry(
            User user,
            int delta,
            PointLedgerReason reason,
            PointLedgerRefType refType,
            Long refId,
            LocalDateTime occurredAt
    ) {
        if (delta == 0) {
            throw new IllegalArgumentException("delta must not be zero");
        }

        this.user = user;
        this.delta = delta;
        this.reason = reason;
        this.refType = refType;
        this.refId = refId;
        this.occurredAt = occurredAt;
    }

    public Long getId() {
        return id;
    }

    public User getUser() {
        return user;
    }

    public int getDelta() {
        return delta;
    }

    public PointLedgerReason getReason() {
        return reason;
    }

    public PointLedgerRefType getRefType() {
        return refType;
    }

    public Long getRefId() {
        return refId;
    }

    public LocalDateTime getOccurredAt() {
        return occurredAt;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
