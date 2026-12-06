package com.layerstudio.backend.operationalreport.service;

import com.layerstudio.backend.operationalreport.domain.OperationalReport;
import com.layerstudio.backend.operationalreport.domain.OperationalReportNotification;
import com.layerstudio.backend.operationalreport.repository.OperationalReportNotificationRepository;
import com.layerstudio.backend.operationalreport.repository.OperationalReportRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OperationalReportNotificationStore {

    private final OperationalReportRepository operationalReportRepository;
    private final OperationalReportNotificationRepository notificationRepository;

    public OperationalReportNotificationStore(
            OperationalReportRepository operationalReportRepository,
            OperationalReportNotificationRepository notificationRepository
    ) {
        this.operationalReportRepository = operationalReportRepository;
        this.notificationRepository = notificationRepository;
    }

    @Transactional(readOnly = true, propagation = Propagation.REQUIRES_NEW)
    public SlackNotificationPayload loadPayload(Long operationalReportId) {
        OperationalReport operationalReport = operationalReportRepository
                .findById(operationalReportId)
                .orElseThrow();

        return new SlackNotificationPayload(
                operationalReport.getId(),
                operationalReport.getType().name(),
                operationalReport.getCategory(),
                operationalReport.getSubmittedBy().getNickname(),
                operationalReport.getSubmittedBy().getEmail(),
                operationalReport.getContent()
        );
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordSkipped(Long operationalReportId, String channel, String reason) {
        notificationRepository.save(
                OperationalReportNotification.skipped(
                        operationalReportRepository.getReferenceById(operationalReportId),
                        channel,
                        reason
                )
        );
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordSent(Long operationalReportId, String channel) {
        notificationRepository.save(
                OperationalReportNotification.sent(
                        operationalReportRepository.getReferenceById(operationalReportId),
                        channel
                )
        );
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordFailed(Long operationalReportId, String channel, String reason) {
        notificationRepository.save(
                OperationalReportNotification.failed(
                        operationalReportRepository.getReferenceById(operationalReportId),
                        channel,
                        reason
                )
        );
    }

    public record SlackNotificationPayload(
            Long operationalReportId,
            String type,
            String category,
            String submittedByNickname,
            String submittedByEmail,
            String content
    ) {
    }
}
