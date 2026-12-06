package com.layerstudio.backend.operationalreport.service;

import com.layerstudio.backend.auth.session.AuthenticatedUser;
import com.layerstudio.backend.global.error.BusinessException;
import com.layerstudio.backend.global.error.ErrorCode;
import com.layerstudio.backend.operationalreport.domain.OperationalReport;
import com.layerstudio.backend.operationalreport.domain.OperationalReportStatus;
import com.layerstudio.backend.operationalreport.domain.OperationalReportType;
import com.layerstudio.backend.operationalreport.dto.CreateOperationalReportRequest;
import com.layerstudio.backend.operationalreport.dto.CreateOperationalReportResponse;
import com.layerstudio.backend.operationalreport.dto.MyOperationalReportItemResponse;
import com.layerstudio.backend.operationalreport.dto.MyOperationalReportListResponse;
import com.layerstudio.backend.operationalreport.dto.OperationalReportListItemResponse;
import com.layerstudio.backend.operationalreport.dto.OperationalReportListResponse;
import com.layerstudio.backend.operationalreport.dto.UpdateOperationalReportReplyResponse;
import com.layerstudio.backend.operationalreport.dto.UpdateOperationalReportStatusResponse;
import com.layerstudio.backend.operationalreport.event.OperationalReportCreatedEvent;
import com.layerstudio.backend.operationalreport.repository.OperationalReportRepository;
import com.layerstudio.backend.user.domain.User;
import com.layerstudio.backend.user.repository.UserRepository;
import java.util.Comparator;
import org.springframework.stereotype.Service;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class OperationalReportService {

    private final OperationalReportRepository operationalReportRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final UserRepository userRepository;

    public OperationalReportService(
            OperationalReportRepository operationalReportRepository,
            ApplicationEventPublisher eventPublisher,
            UserRepository userRepository
    ) {
        this.operationalReportRepository = operationalReportRepository;
        this.eventPublisher = eventPublisher;
        this.userRepository = userRepository;
    }

    @Transactional
    public CreateOperationalReportResponse create(
            AuthenticatedUser authenticatedUser,
            CreateOperationalReportRequest request
    ) {
        User submittedBy = getUser(authenticatedUser);
        OperationalReport operationalReport = new OperationalReport(
                submittedBy,
                request.type(),
                request.category(),
                request.content()
        );

        OperationalReport savedOperationalReport =
                operationalReportRepository.save(operationalReport);
        eventPublisher.publishEvent(
                new OperationalReportCreatedEvent(savedOperationalReport.getId())
        );

        return CreateOperationalReportResponse.from(savedOperationalReport);
    }

    public MyOperationalReportListResponse getMyList(AuthenticatedUser authenticatedUser) {
        return MyOperationalReportListResponse.from(
                operationalReportRepository
                        .findTop50BySubmittedByIdOrderByCreatedAtDescIdDesc(authenticatedUser.id())
                        .stream()
                        .map(MyOperationalReportItemResponse::from)
                        .toList()
        );
    }

    public OperationalReportListResponse getList(
            OperationalReportType type,
            OperationalReportStatus status
    ) {
        return OperationalReportListResponse.from(
                operationalReportRepository.findAll()
                        .stream()
                        .filter(operationalReport -> matchesType(operationalReport, type))
                        .filter(operationalReport -> matchesStatus(operationalReport, status))
                        .sorted(Comparator.comparing(OperationalReport::getCreatedAt).reversed())
                        .map(OperationalReportListItemResponse::from)
                        .toList()
        );
    }

    @Transactional
    public UpdateOperationalReportStatusResponse updateStatus(
            AuthenticatedUser authenticatedUser,
            Long operationalReportId,
            OperationalReportStatus status
    ) {
        User admin = getUser(authenticatedUser);
        OperationalReport operationalReport = operationalReportRepository.findById(operationalReportId)
                .orElseThrow(() -> new BusinessException(ErrorCode.OPERATIONAL_REPORT_NOT_FOUND));
        operationalReport.changeStatus(status, admin);

        return UpdateOperationalReportStatusResponse.from(operationalReport);
    }

    @Transactional
    public UpdateOperationalReportReplyResponse updateReply(
            AuthenticatedUser authenticatedUser,
            Long operationalReportId,
            String reply
    ) {
        User admin = getUser(authenticatedUser);
        OperationalReport operationalReport = operationalReportRepository.findById(operationalReportId)
                .orElseThrow(() -> new BusinessException(ErrorCode.OPERATIONAL_REPORT_NOT_FOUND));

        operationalReport.changeReply(reply, admin);

        return UpdateOperationalReportReplyResponse.from(operationalReport);
    }

    private User getUser(AuthenticatedUser authenticatedUser) {
        return userRepository.findById(authenticatedUser.id())
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
    }

    private boolean matchesType(OperationalReport operationalReport, OperationalReportType type) {
        if (type == null) {
            return true;
        }

        return operationalReport.getType() == type;
    }

    private boolean matchesStatus(
            OperationalReport operationalReport,
            OperationalReportStatus status
    ) {
        if (status == null) {
            return true;
        }

        return operationalReport.getStatus() == status;
    }
}
