package com.edualto.learning.service;

import com.edualto.common.exception.BusinessException;
import com.edualto.course.domain.LessonType;
import com.edualto.course.dto.LearningLessonResponse;
import com.edualto.course.service.CourseLearningAccessService;
import com.edualto.enrollment.service.EnrollmentService;
import com.edualto.learning.dto.VideoCheckpointAnswerRequest;
import com.edualto.learning.dto.VideoCheckpointRequest;
import com.edualto.learning.dto.VideoCheckpointResponse;
import com.edualto.learning.dto.VideoCheckpointUpdateRequest;
import com.edualto.learning.repository.VideoCheckpointRepository;
import com.edualto.learning.repository.VideoCheckpointRepository.VideoLesson;
import com.edualto.user.service.UserService;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class VideoCheckpointService {
    private final VideoCheckpointRepository checkpoints;
    private final UserService users;
    private final EnrollmentService enrollments;
    private final CourseLearningAccessService courses;

    public VideoCheckpointService(VideoCheckpointRepository checkpoints, UserService users,
            EnrollmentService enrollments, CourseLearningAccessService courses) {
        this.checkpoints = checkpoints;
        this.users = users;
        this.enrollments = enrollments;
        this.courses = courses;
    }

    @Transactional(readOnly = true)
    public List<VideoCheckpointResponse> listForInstructor(UUID instructorId, UUID courseId, UUID lessonId) {
        requireOwner(instructorId, courseId, lessonId, false);
        return checkpoints.questions(lessonId);
    }

    @Transactional
    public List<VideoCheckpointResponse> replaceForInstructor(UUID instructorId, UUID courseId, UUID lessonId,
            VideoCheckpointUpdateRequest request) {
        VideoLesson lesson = requireOwner(instructorId, courseId, lessonId, true);
        Map<Integer, VideoCheckpointResponse> remaining = new HashMap<>();
        checkpoints.questions(lessonId).forEach(q -> remaining.put(q.atSecond(), q));
        int previous = 0;
        for (VideoCheckpointRequest input : request.checkpoints()) {
            List<String> options = input.options().stream().map(String::strip).toList();
            if (input.atSecond() <= previous || input.correctIndex() >= options.size()
                    || options.stream().map(value -> value.toLowerCase(Locale.ROOT)).distinct().count() != options.size()
                    || (lesson.durationSeconds() > 0 && input.atSecond() >= lesson.durationSeconds())) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_VIDEO_CHECKPOINT",
                        "Kiểm tra thứ tự, thời lượng video và các phương án trả lời");
            }
            previous = input.atSecond();
            String prompt = input.prompt().strip();
            VideoCheckpointResponse old = remaining.remove(input.atSecond());
            if (old != null) {
                // Compare decoded values. PostgreSQL normalizes whitespace in jsonb.
                if (old.prompt().equals(prompt) && old.options().equals(options)
                        && input.correctIndex().equals(old.correctIndex())) continue;
                // A changed question gets a new id so an old form cannot answer the new question.
                checkpoints.remove(old.id());
            }
            checkpoints.add(lessonId, new VideoCheckpointRequest(input.atSecond(), prompt, options, input.correctIndex()));
        }
        remaining.values().forEach(q -> checkpoints.remove(q.id()));
        return checkpoints.questions(lessonId);
    }

    @Transactional(readOnly = true)
    public List<VideoCheckpointResponse> listForLearner(UUID studentId, UUID lessonId) {
        requireEnrolledVideo(studentId, lessonId);
        return checkpoints.forStudent(lessonId, studentId);
    }

    @Transactional
    public VideoCheckpointResponse answer(UUID studentId, UUID lessonId, UUID checkpointId,
            VideoCheckpointAnswerRequest request) {
        LearningLessonResponse lesson = requireEnrolledVideo(studentId, lessonId);
        lockForGrading(lesson);
        VideoCheckpointResponse question = checkpoints.findQuestion(lessonId, checkpointId);
        if (question == null) throw notFound();
        if (request.selectedIndex() >= question.options().size()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_CHECKPOINT_OPTION",
                    "Lựa chọn câu hỏi không hợp lệ");
        }
        if (checkpoints.hasUnansweredBefore(lessonId, studentId, question.atSecond())) {
            throw new BusinessException(HttpStatus.CONFLICT, "VIDEO_CHECKPOINT_ORDER_REQUIRED",
                    "Hãy trả lời đúng câu hỏi trước đó để tiếp tục");
        }
        boolean correct = checkpoints.saveAnswer(checkpointId, studentId, request.selectedIndex(),
                request.selectedIndex().equals(question.correctIndex()));
        return new VideoCheckpointResponse(checkpointId, question.atSecond(), question.prompt(),
                question.options(), null, true, correct);
    }

    // Called inside LearningService.complete after publication and enrollment checks.
    void requireCompleted(UUID studentId, LearningLessonResponse lesson) {
        lockForGrading(lesson);
        if (checkpoints.hasUnansweredBefore(lesson.id(), studentId, Integer.MAX_VALUE)) {
            throw new BusinessException(HttpStatus.CONFLICT, "VIDEO_CHECKPOINTS_REQUIRED",
                    "Hãy trả lời đúng các câu hỏi trong video trước khi hoàn thành bài học");
        }
    }

    private void lockForGrading(LearningLessonResponse lesson) {
        if (checkpoints.findVideo(lesson.courseId(), lesson.id(), false, true) == null) throw notFound();
    }

    private LearningLessonResponse requireEnrolledVideo(UUID studentId, UUID lessonId) {
        LearningLessonResponse lesson = courses.requirePublishedLesson(lessonId);
        enrollments.requireEnrollment(studentId, lesson.courseId());
        if (lesson.lessonType() != LessonType.VIDEO) {
            throw new BusinessException(HttpStatus.CONFLICT, "LESSON_TYPE_NOT_SUPPORTED",
                    "Câu hỏi theo thời gian chỉ áp dụng cho bài học video");
        }
        return lesson;
    }

    private VideoLesson requireOwner(UUID instructorId, UUID courseId, UUID lessonId, boolean editing) {
        users.requireActiveInstructor(instructorId);
        VideoLesson lesson = checkpoints.findVideo(courseId, lessonId, editing, false);
        if (lesson == null) throw notFound();
        if (!lesson.instructorId().equals(instructorId)) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "INSTRUCTOR_OWNERSHIP_REQUIRED",
                    "Bạn không có quyền cấu hình bài học này");
        }
        return lesson;
    }

    private BusinessException notFound() {
        return new BusinessException(HttpStatus.NOT_FOUND, "VIDEO_CHECKPOINT_NOT_FOUND",
                "Không tìm thấy câu hỏi hoặc bài học video");
    }
}
