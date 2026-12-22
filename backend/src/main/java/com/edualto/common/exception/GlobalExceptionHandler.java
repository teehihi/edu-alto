package com.edualto.common.exception;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorResponse> handleUploadSize(MaxUploadSizeExceededException exception, HttpServletRequest request) {
        logCurriculumImportRejection(HttpStatus.CONTENT_TOO_LARGE, "FILE_TOO_LARGE", request);
        ErrorResponse response = ErrorResponse.of(
                "FILE_TOO_LARGE",
                "Kích thước tệp vượt quá giới hạn 5MB. Vui lòng chọn tệp nhỏ hơn.",
                List.of(),
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.CONTENT_TOO_LARGE).body(response);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException exception, HttpServletRequest request) {
        logCurriculumImportRejection(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", request);
        List<ErrorDetail> details = exception.getBindingResult()
                .getFieldErrors()
                .stream()
                .map(error -> new ErrorDetail(error.getField(), error.getDefaultMessage()))
                .toList();

        ErrorResponse response = ErrorResponse.of(
                "VALIDATION_ERROR",
                "Dữ liệu không hợp lệ",
                details,
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleNotReadable(HttpMessageNotReadableException exception, HttpServletRequest request) {
        logCurriculumImportRejection(HttpStatus.BAD_REQUEST, "INVALID_PAYLOAD", request);
        ErrorResponse response = ErrorResponse.of(
                "INVALID_PAYLOAD",
                "Dữ liệu yêu cầu không hợp lệ hoặc sai định dạng",
                List.of(),
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleParameterType(MethodArgumentTypeMismatchException exception, HttpServletRequest request) {
        logCurriculumImportRejection(HttpStatus.BAD_REQUEST, "INVALID_PARAMETER", request);
        ErrorResponse response = ErrorResponse.of(
                "INVALID_PARAMETER",
                "Tham số yêu cầu không đúng định dạng",
                List.of(),
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
    }

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ErrorResponse> handleBusiness(BusinessException exception, HttpServletRequest request) {
        logCurriculumImportRejection(exception.getStatus(), exception.getCode(), request);
        ErrorResponse response = ErrorResponse.of(
                exception.getCode(),
                exception.getMessage(),
                List.of(),
                request.getRequestURI()
        );
        return ResponseEntity.status(exception.getStatus()).body(response);
    }

    @ExceptionHandler({AuthenticationException.class, BadCredentialsException.class})
    public ResponseEntity<ErrorResponse> handleAuthentication(Exception exception, HttpServletRequest request) {
        logCurriculumImportRejection(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", request);
        ErrorResponse response = ErrorResponse.of(
                "UNAUTHORIZED",
                "Vui lòng đăng nhập để tiếp tục",
                List.of(),
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception exception, HttpServletRequest request) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause.getMessage() != null && cause.getMessage().contains("COURSE_PENDING_APPROVAL_LOCK")) {
                ErrorResponse response = ErrorResponse.of("COURSE_PENDING_APPROVAL", "Không thể sửa khóa học đang chờ phê duyệt.", List.of(), request.getRequestURI());
                return ResponseEntity.status(HttpStatus.CONFLICT).body(response);
            }
        }
        log.error("Unhandled API exception at {}", request.getRequestURI(), exception);
        ErrorResponse response = ErrorResponse.of(
                "INTERNAL_SERVER_ERROR",
                "Hệ thống đang gặp sự cố. Vui lòng thử lại sau.",
                List.of(),
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
    }

    private void logCurriculumImportRejection(HttpStatus status, String code, HttpServletRequest request) {
        if (request.getRequestURI().contains("/curriculum-imports")) {
            log.warn("Curriculum import API rejected: method={}, path={}, status={}, code={}",
                    request.getMethod(), request.getRequestURI(), status.value(), code);
        }
    }
}
