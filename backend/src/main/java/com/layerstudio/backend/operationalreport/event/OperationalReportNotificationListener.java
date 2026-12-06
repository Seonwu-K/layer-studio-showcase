package com.layerstudio.backend.operationalreport.event;

import com.layerstudio.backend.operationalreport.service.OperationalReportNotificationService;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class OperationalReportNotificationListener {

    private final OperationalReportNotificationService notificationService;

    public OperationalReportNotificationListener(
            OperationalReportNotificationService notificationService
    ) {
        this.notificationService = notificationService;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void notifyReportCreated(OperationalReportCreatedEvent event) {
        notificationService.notifyReportCreated(event.operationalReportId());
    }
}
