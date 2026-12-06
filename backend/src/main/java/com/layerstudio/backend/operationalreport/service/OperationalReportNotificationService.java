package com.layerstudio.backend.operationalreport.service;

import com.layerstudio.backend.global.config.AppProperties;
import com.layerstudio.backend.operationalreport.service.OperationalReportNotificationStore.SlackNotificationPayload;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

@Service
public class OperationalReportNotificationService {

    private static final String CHANNEL_SLACK_WEBHOOK = "SLACK_WEBHOOK";
    private static final String WEBHOOK_NOT_CONFIGURED_MESSAGE =
            "Slack webhook URL is not configured.";

    private final AppProperties appProperties;
    private final OperationalReportNotificationStore notificationStore;
    private final RestClient restClient;

    public OperationalReportNotificationService(
            AppProperties appProperties,
            OperationalReportNotificationStore notificationStore,
            RestClient.Builder restClientBuilder
    ) {
        this.appProperties = appProperties;
        this.notificationStore = notificationStore;
        this.restClient = restClientBuilder
                .requestFactory(createRequestFactory(appProperties))
                .build();
    }

    public void notifyReportCreated(Long operationalReportId) {
        SlackNotificationPayload payload = notificationStore.loadPayload(operationalReportId);
        String webhookUrl = appProperties.getNotifications()
                .getOperationalReport()
                .getSlack()
                .getWebhookUrl();

        if (webhookUrl == null || webhookUrl.isBlank()) {
            notificationStore.recordSkipped(
                    operationalReportId,
                    CHANNEL_SLACK_WEBHOOK,
                    WEBHOOK_NOT_CONFIGURED_MESSAGE
            );
            return;
        }

        try {
            restClient.post()
                    .uri(webhookUrl)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("text", createSlackText(payload)))
                    .retrieve()
                    .toBodilessEntity();

            notificationStore.recordSent(
                    operationalReportId,
                    CHANNEL_SLACK_WEBHOOK
            );
        } catch (RuntimeException exception) {
            notificationStore.recordFailed(
                    operationalReportId,
                    CHANNEL_SLACK_WEBHOOK,
                    failureMessage(exception)
            );
        }
    }

    private SimpleClientHttpRequestFactory createRequestFactory(AppProperties appProperties) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        var timeout = appProperties.getNotifications()
                .getOperationalReport()
                .getSlack()
                .getTimeout();
        requestFactory.setConnectTimeout(timeout);
        requestFactory.setReadTimeout(timeout);
        return requestFactory;
    }

    private String createSlackText(SlackNotificationPayload payload) {
        return """
                [Layer Studio] 새 운영 리포트가 접수되었습니다.
                - 리포트 ID: #%d
                - 유형: %s
                - 카테고리: %s
                - 제출자: %s (%s)
                - 내용: %s
                """.formatted(
                payload.operationalReportId(),
                payload.type(),
                payload.category(),
                payload.submittedByNickname(),
                payload.submittedByEmail(),
                payload.content()
        );
    }

    private String failureMessage(RuntimeException exception) {
        String message = exception.getMessage();
        if (message == null || message.isBlank()) {
            return exception.getClass().getSimpleName();
        }

        return message;
    }
}
