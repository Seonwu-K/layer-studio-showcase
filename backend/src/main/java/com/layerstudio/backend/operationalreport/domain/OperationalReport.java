package com.layerstudio.backend.operationalreport.domain;

import com.layerstudio.backend.global.common.BaseTimeEntity;
import com.layerstudio.backend.user.domain.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

@Entity
@Table(name = "operational_reports")
public class OperationalReport extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "submitted_by", nullable = false)
    private User submittedBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 40)
    private OperationalReportType type;

    @Column(name = "category", nullable = false, length = 100)
    private String category;

    @Column(name = "content", nullable = false, columnDefinition = "TEXT")
    private String content;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 40)
    private OperationalReportStatus status;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "handled_by")
    private User handledBy;

    @Column(name = "handled_at")
    private LocalDateTime handledAt;

    @Column(name = "admin_reply", length = 1000)
    private String adminReply;

    @Column(name = "replied_at")
    private LocalDateTime repliedAt;

    protected OperationalReport() {
    }

    public OperationalReport(
            User submittedBy,
            OperationalReportType type,
            String category,
            String content
    ) {
        this.submittedBy = submittedBy;
        this.type = type;
        this.category = category;
        this.content = content;
        this.status = OperationalReportStatus.RECEIVED;
    }

    public void changeStatus(OperationalReportStatus nextStatus, User admin) {
        status = nextStatus;
        handledBy = admin;
        handledAt = LocalDateTime.now();
    }

    /** 운영자 답변을 남기거나 고친다. 비우면 답변을 지운다. */
    public void changeReply(String reply, User admin) {
        String trimmed = reply == null ? "" : reply.trim();
        if (trimmed.isEmpty()) {
            adminReply = null;
            repliedAt = null;
        } else {
            adminReply = trimmed;
            repliedAt = LocalDateTime.now();
        }
        handledBy = admin;
        handledAt = LocalDateTime.now();
    }

    public Long getId() {
        return id;
    }

    public User getSubmittedBy() {
        return submittedBy;
    }

    public OperationalReportType getType() {
        return type;
    }

    public String getCategory() {
        return category;
    }

    public String getContent() {
        return content;
    }

    public OperationalReportStatus getStatus() {
        return status;
    }

    public User getHandledBy() {
        return handledBy;
    }

    public LocalDateTime getHandledAt() {
        return handledAt;
    }

    public String getAdminReply() {
        return adminReply;
    }

    public LocalDateTime getRepliedAt() {
        return repliedAt;
    }
}
