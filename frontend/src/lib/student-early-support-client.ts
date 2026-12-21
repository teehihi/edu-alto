import { apiRequest } from "@/lib/api";

export type EarlySupportSuggestion = {
  courseId: string;
  courseTitle: string;
  lessonId: string;
  lessonTitle: string;
  actionHref: string;
  completedLessons: number;
  totalLessons: number;
  daysInactive: number;
  hasActivity: boolean;
  remindedAt: string | null;
};

export type StudentEarlySupportResponse = {
  emailOptOut: boolean;
  suggestion: EarlySupportSuggestion | null;
};

export async function fetchStudentEarlySupport(
  accessToken: string,
): Promise<StudentEarlySupportResponse> {
  return apiRequest<StudentEarlySupportResponse>("/me/learning-analytics/early-support", {
    accessToken,
  });
}

export async function updateStudentEarlySupportEmailPreference(
  accessToken: string,
  emailOptOut: boolean,
): Promise<Pick<StudentEarlySupportResponse, "emailOptOut">> {
  return apiRequest<Pick<StudentEarlySupportResponse, "emailOptOut">>(
    "/me/learning-analytics/early-support/email-preference",
    {
      method: "PUT",
      accessToken,
      body: { emailOptOut },
    },
  );
}
