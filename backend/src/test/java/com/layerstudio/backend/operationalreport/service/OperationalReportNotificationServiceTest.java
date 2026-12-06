package com.layerstudio.backend.operationalreport.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.layerstudio.backend.global.config.AppProperties;
import com.layerstudio.backend.operationalreport.service.OperationalReportNotificationStore.SlackNotificationPayload;
import java.io.IOException;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.client.RestClient;

@ExtendWith(MockitoExtension.class)
class OperationalReportNotificationServiceTest {

    private static final String CHANNEL_SLACK_WEBHOOK = "SLACK_WEBHOOK";
    private static final Long REPORT_ID = 1L;

    @Mock
    private OperationalReportNotificationStore notificationStore;

    private MockWebServer mockWebServer;
    private AppProperties appProperties;
    private OperationalReportNotificationService service;

    @BeforeEach
    void setUp() throws IOException {
        mockWebServer = new MockWebServer();
        mockWebServer.start();

        appProperties = new AppProperties();
        appProperties.getNotifications().getOperationalReport().getSlack()
                .setWebhookUrl(mockWebServer.url("/slack-webhook").toString());

        service = new OperationalReportNotificationService(appProperties, notificationStore, RestClient.builder());

        when(notificationStore.loadPayload(REPORT_ID)).thenReturn(
                new SlackNotificationPayload(REPORT_ID, "BUG", "화면 오류", "테스트학생", "student@layerstudio.local", "내용")
        );
    }

    @AfterEach
    void tearDown() throws IOException {
        mockWebServer.shutdown();
    }

    @Test
    void notifyReportCreated_sendsSlackMessageAndRecordsSent() throws InterruptedException {
        mockWebServer.enqueue(new MockResponse().setResponseCode(200));

        service.notifyReportCreated(REPORT_ID);

        RecordedRequest request = mockWebServer.takeRequest();
        assertThat(request.getMethod()).isEqualTo("POST");
        assertThat(request.getBody().readUtf8()).contains("화면 오류").contains("테스트학생");

        verify(notificationStore).recordSent(REPORT_ID, CHANNEL_SLACK_WEBHOOK);
        verify(notificationStore, never()).recordFailed(eq(REPORT_ID), anyString(), anyString());
        verify(notificationStore, never()).recordSkipped(eq(REPORT_ID), anyString(), anyString());
    }

    @Test
    void notifyReportCreated_recordsFailedOnServerError() {
        mockWebServer.enqueue(new MockResponse().setResponseCode(500));

        service.notifyReportCreated(REPORT_ID);

        verify(notificationStore).recordFailed(eq(REPORT_ID), eq(CHANNEL_SLACK_WEBHOOK), anyString());
        verify(notificationStore, never()).recordSent(REPORT_ID, CHANNEL_SLACK_WEBHOOK);
    }

    @Test
    void notifyReportCreated_skipsWithoutCallingServerWhenWebhookUrlIsBlank() {
        appProperties.getNotifications().getOperationalReport().getSlack().setWebhookUrl("");

        service.notifyReportCreated(REPORT_ID);

        verify(notificationStore).recordSkipped(eq(REPORT_ID), eq(CHANNEL_SLACK_WEBHOOK), anyString());
        verify(notificationStore, never()).recordSent(REPORT_ID, CHANNEL_SLACK_WEBHOOK);
        assertThat(mockWebServer.getRequestCount()).isZero();
    }
}
