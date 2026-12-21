import { apiRequest } from "@/lib/api";

export type InstructorVideoCheckpoint = {
  atSecond: number;
  prompt: string;
  options: string[];
  correctIndex: number;
};

function checkpointsPath(courseId: string, lessonId: string) {
  return `/instructor/courses/${encodeURIComponent(courseId)}/lessons/${encodeURIComponent(lessonId)}/video-checkpoints`;
}

export function fetchInstructorCheckpoints(
  courseId: string,
  lessonId: string,
  accessToken: string,
  signal: AbortSignal,
) {
  return apiRequest<InstructorVideoCheckpoint[]>(checkpointsPath(courseId, lessonId), {
    accessToken,
    signal,
  });
}

export function saveInstructorCheckpoints(
  courseId: string,
  lessonId: string,
  checkpoints: InstructorVideoCheckpoint[],
  accessToken: string,
) {
  return apiRequest<InstructorVideoCheckpoint[]>(checkpointsPath(courseId, lessonId), {
    method: "PUT",
    accessToken,
    body: { checkpoints },
  });
}
