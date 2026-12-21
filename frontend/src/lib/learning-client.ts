import { apiPageRequest, apiRequest } from "@/lib/api";
import type { LessonAttachment } from "@/types/lesson-attachment";

export type Enrollment = {
  id: string;
  courseId: string;
  courseTitle: string;
  courseSlug: string;
  thumbnailUrl?: string | null;
  courseStatus: string;
  status: string;
  enrolledAt: string;
};

export type LessonContent = {
  id: string;
  courseId: string;
  sectionId: string;
  title: string;
  lessonType: string;
  content: string | null;
  description: string | null;
  objectives: string[];
  attachments: LessonAttachment[];
  thumbnailUrl?: string | null;
};

export type LessonResourceDownload = {
  attachmentId: string;
  downloadUrl: string;
  expiresAt: string;
};

export type LessonVideoAccess = {
  lessonId: string;
  videoUrl: string;
  expiresAt: string;
};

export type VideoCheckpoint = {
  id: string;
  atSecond: number;
  prompt: string;
  options: string[];
  answered: boolean;
  answeredCorrect: boolean;
};

export type VideoCheckpointAnswer = {
  selectedIndex: number;
};

export type CourseProgress = {
  courseId: string;
  totalLessons: number;
  completedLessons: number;
  progressPercent: number;
  completed: boolean;
  completedLessonIds?: string[];
};

export type LearningNote = {
  id: string;
  title: string;
  content: string;
  lessonId: string | null;
  videoSecond: number | null;
  createdAt: string;
  updatedAt: string;
};

export type LearningNoteInput = {
  title: string;
  content: string;
  lessonId?: string | null;
  videoSecond?: number | null;
};

export type SavedLesson = {
  id: string;
  lessonId: string;
  courseId: string;
  courseSlug: string;
  courseTitle: string;
  sectionTitle: string;
  lessonTitle: string;
  lessonType: string;
  durationSeconds: number | null;
  savedAt: string;
};

export type SavedLessonResource = {
  id: string;
  attachmentId: string;
  lessonId: string;
  courseId: string;
  courseSlug: string;
  courseTitle: string;
  sectionTitle: string;
  lessonTitle: string;
  fileName: string;
  contentType: string;
  contentLength: number;
  savedAt: string;
};

export type LearningCurriculum = {
  courseId: string;
  slug: string;
  sections: {
    id: string;
    title: string;
    lessons: {
      id: string;
      title: string;
      lessonType: string;
      durationSeconds: number | null;
      preview: boolean;
    }[];
  }[];
};

export type LearningQuiz = {
  id: string;
  lessonId: string;
  lessonTitle: string;
  passingScore: number;
  questionCount: number;
  questionsPerAttempt: number;
  durationMinutes: number;
  dueAt?: string | null;
  questions: {
    id: string;
    prompt: string;
    position: number;
    options: { id: string; label: string; position: number }[];
  }[];
};

export type LearningQuizSession = {
  id: string;
  quizId: string;
  startedAt: string;
  expiresAt: string | null;
  passingScore: number;
  questions: LearningQuiz["questions"];
};

export type LearningQuizActivityEvent = {
  eventType: "TAB_HIDDEN" | "WINDOW_BLUR";
  occurredAt: string;
};

export type LearningQuizAttempt = {
  id: string;
  quizId: string;
  score: number;
  correctAnswers: number;
  totalQuestions: number;
  passed: boolean;
  submittedAt: string;
  activityEventCount: number;
  review: {
    questionId: string;
    position: number;
    prompt: string;
    selectedOptionId: string | null;
    selectedOptionLabel: string | null;
    correctOptionId: string;
    correctOptionLabel: string;
    correct: boolean;
  }[];
};

export type LearningQuizAnswer = { questionId: string; optionId: string };

export async function fetchMyEnrollments(accessToken: string) {
  return apiPageRequest<Enrollment>("/me/enrollments?page=0&size=100&sort=enrolledAt,desc", {
    accessToken,
  });
}

export async function fetchCourseProgress(accessToken: string, courseId: string) {
  return apiRequest<CourseProgress>(`/me/courses/${encodeURIComponent(courseId)}/progress`, {
    accessToken,
  });
}

export async function fetchBatchCourseProgress(accessToken: string) {
  return apiRequest<CourseProgress[]>("/me/courses/progress-summary", {
    accessToken,
  });
}

export async function enrollInCourse(accessToken: string, courseId: string) {
  return apiRequest<string>(`/courses/${encodeURIComponent(courseId)}/enrollments`, {
    method: "POST",
    accessToken,
  });
}

export async function fetchLearningLesson(accessToken: string, lessonId: string) {
  return apiRequest<LessonContent>(`/lessons/${encodeURIComponent(lessonId)}`, { accessToken });
}

export async function fetchLessonVideoAccess(accessToken: string, lessonId: string) {
  return apiRequest<LessonVideoAccess>(`/lessons/${encodeURIComponent(lessonId)}/video-access`, {
    accessToken,
  });
}

export async function fetchVideoCheckpoints(
  accessToken: string,
  lessonId: string,
  signal?: AbortSignal,
) {
  return apiRequest<VideoCheckpoint[]>(
    `/lessons/${encodeURIComponent(lessonId)}/video-checkpoints`,
    { accessToken, signal },
  );
}

export async function answerVideoCheckpoint(
  accessToken: string,
  lessonId: string,
  checkpointId: string,
  selectedIndex: number,
  signal?: AbortSignal,
) {
  return apiRequest<VideoCheckpoint>(
    `/lessons/${encodeURIComponent(lessonId)}/video-checkpoints/${encodeURIComponent(checkpointId)}/answer`,
    {
      method: "POST",
      accessToken,
      signal,
      body: { selectedIndex } satisfies VideoCheckpointAnswer,
    },
  );
}

export async function fetchLessonResourceDownload(
  accessToken: string,
  lessonId: string,
  attachmentId: string,
) {
  return apiRequest<LessonResourceDownload>(
    `/lessons/${encodeURIComponent(lessonId)}/resources/${encodeURIComponent(attachmentId)}/download`,
    { accessToken },
  );
}

export function triggerResourceDownload(downloadUrl: string) {
  const downloadLink = document.createElement("a");
  downloadLink.href = downloadUrl;
  downloadLink.target = "_self";
  downloadLink.hidden = true;
  document.body.append(downloadLink);
  downloadLink.click();
  downloadLink.remove();
}

export async function fetchLearningQuiz(accessToken: string, lessonId: string) {
  return apiRequest<LearningQuiz>(`/lessons/${encodeURIComponent(lessonId)}/quiz`, {
    accessToken,
  });
}

export async function startLearningQuiz(accessToken: string, lessonId: string) {
  return apiRequest<LearningQuizSession>(`/lessons/${encodeURIComponent(lessonId)}/quiz-sessions`, {
    method: "POST",
    accessToken,
  });
}

export async function submitLearningQuiz(
  accessToken: string,
  lessonId: string,
  sessionId: string,
  answers: LearningQuizAnswer[],
  activityEvents: LearningQuizActivityEvent[],
) {
  return apiRequest<LearningQuizAttempt>(`/lessons/${encodeURIComponent(lessonId)}/quiz-attempts`, {
    method: "POST",
    accessToken,
    body: { sessionId, answers, activityEvents },
  });
}

export async function completeLearningLesson(accessToken: string, lessonId: string) {
  return apiRequest<CourseProgress>(`/lessons/${encodeURIComponent(lessonId)}/complete`, {
    method: "POST",
    accessToken,
  });
}

export async function fetchMyNotes(accessToken: string) {
  return apiPageRequest<LearningNote>("/me/notes?page=0&size=100", { accessToken });
}

export async function createLearningNote(accessToken: string, note: LearningNoteInput) {
  return apiRequest<LearningNote>("/me/notes", { method: "POST", accessToken, body: note });
}

export async function updateLearningNote(
  accessToken: string,
  noteId: string,
  note: LearningNoteInput,
) {
  return apiRequest<LearningNote>(`/me/notes/${encodeURIComponent(noteId)}`, {
    method: "PUT",
    accessToken,
    body: note,
  });
}

export async function deleteLearningNote(accessToken: string, noteId: string) {
  return apiRequest<void>(`/me/notes/${encodeURIComponent(noteId)}`, {
    method: "DELETE",
    accessToken,
  });
}

export async function fetchSavedLessons(accessToken: string, page = 0, size = 20) {
  const params = new URLSearchParams({ page: String(page), size: String(size) });
  return apiPageRequest<SavedLesson>(`/me/saved-lessons?${params.toString()}`, { accessToken });
}

export async function saveLearningLesson(accessToken: string, lessonId: string) {
  return apiRequest<SavedLesson>(`/me/saved-lessons/${encodeURIComponent(lessonId)}`, {
    method: "PUT",
    accessToken,
  });
}

export async function unsaveLearningLesson(accessToken: string, lessonId: string) {
  return apiRequest<void>(`/me/saved-lessons/${encodeURIComponent(lessonId)}`, {
    method: "DELETE",
    accessToken,
  });
}

export async function fetchSavedLessonResources(
  accessToken: string,
  page = 0,
  size = 20,
  courseId?: string,
) {
  const params = new URLSearchParams({ page: String(page), size: String(size) });
  if (courseId) params.set("courseId", courseId);
  return apiPageRequest<SavedLessonResource>(`/me/saved-resources?${params.toString()}`, {
    accessToken,
  });
}

export async function saveLearningResource(accessToken: string, attachmentId: string) {
  return apiRequest<SavedLessonResource>(
    `/me/saved-resources/${encodeURIComponent(attachmentId)}`,
    { method: "PUT", accessToken },
  );
}

export async function unsaveLearningResource(accessToken: string, attachmentId: string) {
  return apiRequest<void>(`/me/saved-resources/${encodeURIComponent(attachmentId)}`, {
    method: "DELETE",
    accessToken,
  });
}

export async function fetchLearningCurriculum(accessToken: string, slug: string) {
  return apiRequest<LearningCurriculum>(`/courses/${encodeURIComponent(slug)}/curriculum`, {
    accessToken,
  });
}

export type RecordLearningActivityInput = {
  courseId: string;
  sectionId?: string | null;
  lessonId?: string | null;
  activityType: string;
  occurredAt?: string | null;
  metadata?: string | null;
};

export type LearningActivitySummary = {
  totalActivities: number;
  distinctActiveDays: number;
  countByCategory: Record<string, number>;
};

export type LearningActivitySyncResponse = {
  lessonsSynced: number;
  quizzesSynced: number;
  assignmentsSynced: number;
  enrollmentsSynced: number;
  certificatesSynced: number;
  notesSynced: number;
  discussionsSynced: number;
  commentsSynced: number;
  totalActivities: number;
};

export async function recordLearningActivity(
  accessToken: string,
  activity: RecordLearningActivityInput,
  options?: { keepalive?: boolean },
) {
  return apiRequest<void>("/learning/activities", {
    method: "POST",
    accessToken,
    body: activity,
    keepalive: options?.keepalive,
  });
}

export async function fetchMyLearningActivitySummary(accessToken: string) {
  return apiRequest<LearningActivitySummary>("/learning/activities/me/summary", {
    accessToken,
  });
}

export async function syncLearningActivities(accessToken: string) {
  return apiRequest<LearningActivitySyncResponse>("/learning/activities/sync", {
    method: "POST",
    accessToken,
  });
}
