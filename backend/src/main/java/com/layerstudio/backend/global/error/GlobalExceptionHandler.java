package com.layerstudio.backend.global.error;

import jakarta.servlet.http.HttpServletRequest;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ErrorResponse> handleBusinessException(
            BusinessException exception,
            HttpServletRequest request
    ) {
        ErrorCode errorCode = exception.getErrorCode();

        if (errorCode == ErrorCode.UNAUTHORIZED || errorCode == ErrorCode.FORBIDDEN) {
            log.warn(
                    "security failure path={} method={} code={}",
                    request.getRequestURI(),
                    request.getMethod(),
                    errorCode.name()
            );
        }

        return ResponseEntity
                .status(errorCode.getStatus())
                .body(ErrorResponse.from(errorCode, exception.getMessage()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidationException(
            MethodArgumentNotValidException exception,
            HttpServletRequest request
    ) {
        String invalidFields = exception.getBindingResult()
                .getFieldErrors()
                .stream()
                .map(FieldError::getField)
                .distinct()
                .collect(Collectors.joining(", "));

        log.info(
                "validation failure path={} method={} code={} fields={}",
                request.getRequestURI(),
                request.getMethod(),
                ErrorCode.INVALID_REQUEST.name(),
                invalidFields
        );

        String message = "Request value is invalid.";
        if (!invalidFields.isBlank()) {
            message = "Invalid fields: " + invalidFields;
        }

        return ResponseEntity
                .status(ErrorCode.INVALID_REQUEST.getStatus())
                .body(ErrorResponse.from(ErrorCode.INVALID_REQUEST, message));
    }

    /**
     * 본문 자체를 읽지 못한 경우(JSON 문법 오류, enum에 없는 값 등)를 400으로 내린다.
     *
     * 이게 없으면 계약에 없는 값을 보냈을 때 500이 나간다. 클라이언트 입력 문제인데 서버 오류로
     * 보이고, 공통 error envelope 규칙에서도 벗어난다. 실제로 검수 결정값을 최종 상태 셋으로
     * 좁히고 나서 이 구멍이 드러났다.
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleUnreadableBody(
            HttpMessageNotReadableException exception,
            HttpServletRequest request
    ) {
        log.info(
                "unreadable request body path={} method={} code={}",
                request.getRequestURI(),
                request.getMethod(),
                ErrorCode.INVALID_REQUEST.name()
        );

        return ResponseEntity
                .status(ErrorCode.INVALID_REQUEST.getStatus())
                .body(ErrorResponse.from(ErrorCode.INVALID_REQUEST, "Request body is malformed or has an unsupported value."));
    }

    /**
     * 쿼리·경로 값이 선언한 타입으로 바뀌지 않는 경우(enum에 없는 값, 숫자 자리에 문자 등)를 400으로 내린다.
     *
     * 본문은 {@link #handleUnreadableBody}가 막지만 쿼리와 경로 변수는 다른 예외로 올라와서, 처리하지
     * 않으면 {@code ?status=FOO} 같은 입력이 500으로 나간다. 여기서 이름을 지정해 받는 예외만 400으로
     * 바꾸고 {@code IllegalArgumentException} 전체를 잡지는 않는다. 그렇게 하면 서버 코드의 버그까지
     * 클라이언트 잘못으로 보이게 된다.
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleTypeMismatch(
            MethodArgumentTypeMismatchException exception,
            HttpServletRequest request
    ) {
        return invalidParameter(exception.getName(), request);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ErrorResponse> handleMissingParameter(
            MissingServletRequestParameterException exception,
            HttpServletRequest request
    ) {
        return invalidParameter(exception.getParameterName(), request);
    }

    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<ErrorResponse> handleMissingPart(
            MissingServletRequestPartException exception,
            HttpServletRequest request
    ) {
        return invalidParameter(exception.getRequestPartName(), request);
    }

    // 값 자체는 응답과 로그에 싣지 않는다. 어떤 이름의 입력이 문제인지만 알려준다.
    private ResponseEntity<ErrorResponse> invalidParameter(String name, HttpServletRequest request) {
        log.info(
                "invalid request parameter path={} method={} code={} parameter={}",
                request.getRequestURI(),
                request.getMethod(),
                ErrorCode.INVALID_REQUEST.name(),
                name
        );

        return ResponseEntity
                .status(ErrorCode.INVALID_REQUEST.getStatus())
                .body(ErrorResponse.from(ErrorCode.INVALID_REQUEST, "Invalid parameter: " + name));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleUnknownPath(HttpServletRequest request) {
        return clientError(ErrorCode.NOT_FOUND, request);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleUnsupportedMethod(HttpServletRequest request) {
        return clientError(ErrorCode.METHOD_NOT_ALLOWED, request);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleUnsupportedMediaType(HttpServletRequest request) {
        return clientError(ErrorCode.UNSUPPORTED_MEDIA_TYPE, request);
    }

    // 스캐너와 봇이 없는 경로를 계속 두드린다. 이 요청은 서버 오류가 아니므로 ERROR로 남기지 않는다.
    private ResponseEntity<ErrorResponse> clientError(ErrorCode errorCode, HttpServletRequest request) {
        log.info(
                "client error path={} method={} code={}",
                request.getRequestURI(),
                request.getMethod(),
                errorCode.name()
        );

        return ResponseEntity
                .status(errorCode.getStatus())
                .body(ErrorResponse.from(errorCode));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpectedException(
            Exception exception,
            HttpServletRequest request
    ) {
        log.error(
                "unexpected server error path={} method={} code={}",
                request.getRequestURI(),
                request.getMethod(),
                ErrorCode.INTERNAL_SERVER_ERROR.name(),
                exception
        );

        return ResponseEntity
                .status(ErrorCode.INTERNAL_SERVER_ERROR.getStatus())
                .body(ErrorResponse.from(ErrorCode.INTERNAL_SERVER_ERROR));
    }
}
