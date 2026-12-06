package com.layerstudio.backend.support;

import org.junit.jupiter.api.extension.ConditionEvaluationResult;
import org.junit.jupiter.api.extension.ExecutionCondition;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.testcontainers.DockerClientFactory;

/**
 * Docker 데몬에 실제로 붙을 수 있을 때만 테스트를 실행시키는 조건.
 *
 * Testcontainers 기반 테스트는 Docker가 없는 환경(개발용 샌드박스, Docker를 띄우지 않은
 * 로컬 머신)에서 컨테이너 기동 자체가 안 돼 FAILED로 집계된다. 그러면 로컬 `./gradlew test`가
 * 항상 빨간불로 끝나서, 진짜 회귀와 환경 제약을 사람이 매번 눈으로 구분해야 한다. 실제로
 * 그 노이즈에 묻혀 `JsonPath`가 작은 정수를 `Integer`로 돌려주는 버그를 오래 못 잡은 적이 있다.
 *
 * 그래서 "실패"가 아니라 "건너뜀"으로 표시한다. 건너뛴 테스트는 리포트에 사유와 함께 남으므로
 * 조용히 사라지지 않고, Docker가 있는 CI에서는 평소대로 전부 실행된다.
 */
public class DockerAvailableCondition implements ExecutionCondition {

    private static final ConditionEvaluationResult ENABLED =
            ConditionEvaluationResult.enabled("Docker 사용 가능");

    private static final ConditionEvaluationResult DISABLED = ConditionEvaluationResult.disabled(
            "Docker를 사용할 수 없어 건너뜀 — 이 테스트는 Testcontainers로 실제 Postgres를 띄운다. "
                    + "CI에서는 정상 실행되므로, 로컬에서 확인하려면 Docker를 먼저 기동할 것.");

    // isDockerAvailable()은 사용 가능한 전략을 전부 탐색해서 처음 한 번이 느리다.
    // 테스트 클래스마다 반복 호출되므로 결과를 캐시한다.
    private static volatile Boolean dockerAvailable;

    /**
     * CI처럼 "이 테스트가 반드시 실행돼야 하는" 환경에서 켜는 스위치.
     *
     * 건너뛰기는 로컬 편의를 위한 것이지, 커버리지를 조용히 잃어도 된다는 뜻이 아니다.
     * 이 값이 켜져 있는데 Docker를 못 쓰면 건너뛰지 않고 실패시킨다 — 그러지 않으면
     * CI 설정이 어긋났을 때 "전부 통과"로 보이면서 Postgres 검증만 사라진다.
     */
    private static final String REQUIRE_ENV = "REQUIRE_DOCKER_TESTS";

    @Override
    public ConditionEvaluationResult evaluateExecutionCondition(ExtensionContext context) {
        if (isDockerAvailable()) {
            return ENABLED;
        }

        if (Boolean.parseBoolean(System.getenv(REQUIRE_ENV))) {
            throw new IllegalStateException(
                    REQUIRE_ENV + "=true인데 Docker를 사용할 수 없습니다. Testcontainers 통합 테스트를 "
                            + "건너뛰면 Postgres 검증이 통째로 사라지므로 실패로 처리합니다.");
        }

        return DISABLED;
    }

    private static boolean isDockerAvailable() {
        if (dockerAvailable == null) {
            dockerAvailable = probeDocker();
        }

        return dockerAvailable;
    }

    private static boolean probeDocker() {
        try {
            return DockerClientFactory.instance().isDockerAvailable();
        } catch (Throwable failure) {
            // 소켓은 있는데 API 버전이 안 맞는 환경 등에서는 boolean 반환 대신 예외나
            // ExceptionInInitializerError가 올라온다. 그것도 "사용 불가"로 취급한다.
            return false;
        }
    }
}
