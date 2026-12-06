package com.layerstudio.backend.user.domain;

import com.layerstudio.backend.global.common.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.LocalDateTime;
import org.hibernate.annotations.ColumnDefault;

@Entity
@Table(name = "users")
public class User extends BaseTimeEntity {

    private static final int MAX_SYNC_RATE = 100;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 상점 구매/로그인 시 지연 계산되는 NPC HP 페널티/관리자 상태 변경 등, 여러 요청이 동시에
    // User를 읽고 쓸 수 있는 경로가 많다(자세한 사례는 PR 리뷰 참고). 낙관적 락으로 모든 쓰기
    // 경로가 동일하게 충돌을 감지하게 한다 — 배포된 기존 행도 안전하게 마이그레이션되도록
    // ColumnDefault(0)을 지정한다(ddl-auto: update가 컬럼 추가 시 기존 행을 0으로 채운다).
    @Version
    @Column(name = "version", nullable = false)
    @ColumnDefault("0")
    private Long version;

    @Column(name = "email", nullable = false, unique = true, length = 255)
    private String email;

    @Column(name = "password", nullable = false, length = 255)
    private String password;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "nickname", nullable = false, unique = true, length = 100)
    private String nickname;

    @Column(name = "profile_image_url", length = 1000)
    private String profileImageUrl;

    @Column(name = "discord_user_id", unique = true, length = 32)
    private String discordUserId;

    @Column(name = "discord_username", length = 100)
    private String discordUsername;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 30)
    private UserRole role;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private UserStatus status;

    @Column(name = "sync_rate", nullable = false)
    private int syncRate;

    @Column(name = "exp", nullable = false)
    private int exp;

    @Column(name = "point", nullable = false)
    private int point;

    // 로그인 유저가 딱 한 번 겪는 프롤로그(튜토리얼 겸 세계관 설명)를 이미 봤는지 여부.
    // 이 컬럼 추가 시점 기준 기존 유저는 전부 "이미 봄"으로 간주하고(ColumnDefault),
    // 이 기능 도입 이후 새로 가입하는 유저부터 프롤로그를 보게 한다(필드 기본값 false).
    @Column(name = "has_seen_prologue", nullable = false)
    @ColumnDefault("true")
    private boolean hasSeenPrologue = false;

    // 비비드(NPC) HP가 0%가 된 시점. 장기 방치(7일 이상 0% 유지) 판정에 쓰인다.
    // 0% 초과로 회복되면 null로 되돌린다.
    @Column(name = "zero_sync_rate_since")
    private LocalDateTime zeroSyncRateSince;

    protected User() {
    }

    public User(
            String email,
            String password,
            String name,
            String nickname,
            String profileImageUrl,
            UserRole role,
            UserStatus status,
            int syncRate,
            int exp,
            int point
    ) {
        this(
                email,
                password,
                name,
                nickname,
                profileImageUrl,
                null,
                null,
                role,
                status,
                syncRate,
                exp,
                point
        );
    }

    public User(
            String email,
            String password,
            String name,
            String nickname,
            String profileImageUrl,
            String discordUserId,
            String discordUsername,
            UserRole role,
            UserStatus status,
            int syncRate,
            int exp,
            int point
    ) {
        this.email = email;
        this.password = password;
        this.name = name;
        this.nickname = nickname;
        this.profileImageUrl = profileImageUrl;
        this.discordUserId = discordUserId;
        this.discordUsername = discordUsername;
        this.role = role;
        this.status = status;
        this.syncRate = syncRate;
        this.exp = exp;
        this.point = point;
    }

    public Long getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getPassword() {
        return password;
    }

    public String getName() {
        return name;
    }

    public String getNickname() {
        return nickname;
    }

    public String getProfileImageUrl() {
        return profileImageUrl;
    }

    public String getDiscordUserId() {
        return discordUserId;
    }

    public String getDiscordUsername() {
        return discordUsername;
    }

    public UserRole getRole() {
        return role;
    }

    public UserStatus getStatus() {
        return status;
    }

    public void updateStatus(UserStatus status) {
        this.status = status;
    }

    public void restoreAsApprovedAdmin() {
        this.role = UserRole.ADMIN;
        this.status = UserStatus.APPROVED;
    }

    public void changePassword(String encodedPassword) {
        this.password = encodedPassword;
    }

    /** 저장 전에 blank는 null로 정규화한다. "사진 없음"의 표현이 하나여야 멱등하게 덮어쓸 수 있다. */
    public void updateProfileImageUrl(String profileImageUrl) {
        this.profileImageUrl = (profileImageUrl == null || profileImageUrl.isBlank()) ? null : profileImageUrl;
    }

    public void linkDiscordAccount(String discordUserId, String discordUsername) {
        this.discordUserId = discordUserId;
        this.discordUsername = discordUsername;
    }

    /** 미션 마감을 지킨 채 미제출 상태로 남겨두면 비비드(NPC) HP가 깎인다. 0 밑으로는 내려가지 않는다. */
    public void decreaseSyncRate(int amount, LocalDateTime now) {
        boolean wasAboveZero = this.syncRate > 0;
        this.syncRate = Math.max(0, this.syncRate - amount);

        if (wasAboveZero && this.syncRate == 0) {
            this.zeroSyncRateSince = now;
        }
    }

    /** 배터리 같은 회복 아이템 사용 시 호출한다. 100 위로는 올라가지 않는다. */
    public void increaseSyncRate(int amount) {
        this.syncRate = Math.min(MAX_SYNC_RATE, this.syncRate + amount);

        if (this.syncRate > 0) {
            this.zeroSyncRateSince = null;
        }
    }

    public boolean isSyncRateFull() {
        return syncRate >= MAX_SYNC_RATE;
    }

    public int getSyncRate() {
        return syncRate;
    }

    public boolean hasSeenPrologue() {
        return hasSeenPrologue;
    }

    public void markPrologueSeen() {
        this.hasSeenPrologue = true;
    }

    public LocalDateTime getZeroSyncRateSince() {
        return zeroSyncRateSince;
    }

    public void clearZeroSyncRateSince() {
        this.zeroSyncRateSince = null;
    }

    public int getExp() {
        return exp;
    }

    public int getPoint() {
        return point;
    }

    // 포인트는 PointLedgerService를 통해서만 바꾼다. 여기서 직접 바꾸면 원장에 기록이 남지 않아
    // SUM(point_ledger.delta) = point 불변식이 조용히 깨진다(ADR-011).
    // 잔액 부족 검증은 호출 측의 책임이다. 예전에는 0 밑으로 내려가면 0으로 잘라냈는데, 그러면 원장의
    // 차감액과 실제 차감액이 달라져 불변식이 깨진다. 이제는 잘라내지 않고 드러낸다.
    public void changePoint(int delta) {
        int changed = this.point + delta;
        if (changed < 0) {
            throw new IllegalStateException("point must not become negative: " + this.point + " + " + delta);
        }
        this.point = changed;
    }

    /**
     * 이미 받은 EXP와 포인트를 전액 되돌려줄 수 있는지. 일부만 회수하고 넘어가는 경로를 막는 데 쓴다.
     */
    public boolean canPayBack(int exp, int point) {
        return this.exp >= exp && this.point >= point;
    }

    public boolean canAfford(int price) {
        return point >= price;
    }

    public void changeExp(int delta) {
        int changed = this.exp + delta;
        if (changed < 0) {
            throw new IllegalStateException("exp must not become negative: " + this.exp + " + " + delta);
        }
        this.exp = changed;
    }
}
