package com.edualto.analytics.service;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;

final class StudyReminderCopy {
    private static final DateTimeFormatter VIETNAM = DateTimeFormatter
            .ofPattern("HH:mm dd/MM", Locale.forLanguageTag("vi-VN"))
            .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

    record Copy(String title, String body, String link) {
    }

    private StudyReminderCopy() {
    }

    static Copy forReason(String reason, UUID course, UUID lesson, Instant dueAt) {
        String time = dueAt == null ? "" : " lúc " + VIETNAM.format(dueAt) + " (giờ Việt Nam)";
        return switch (reason) {
            case "ASSIGNMENT_DUE" -> new Copy("Bài tập sắp đến hạn",
                    "Bạn còn một bài tập chưa nộp. Hạn nộp" + time + ". Mở mục Bài tập để xem yêu cầu.",
                    "/learning/assignments");
            case "QUIZ_DUE" -> new Copy("Bài kiểm tra sắp đến hạn",
                    "Bạn còn một bài kiểm tra chưa làm. Hạn dự kiến" + time + ". Mở bài để xem hướng dẫn.",
                    StudySupportService.lessonLink(course, lesson));
            case "INACTIVE" -> new Copy("Tiếp tục bài học của bạn",
                    "Đã một thời gian bạn chưa học khóa này. Khi thuận tiện, học tiếp một bài để lấy lại nhịp nhé.",
                    StudySupportService.lessonLink(course, lesson));
            default -> new Copy(StudySupportService.SUBJECT, StudySupportService.MESSAGE,
                    StudySupportService.lessonLink(course, lesson));
        };
    }
}
