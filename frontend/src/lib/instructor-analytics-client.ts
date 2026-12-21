import { apiRequest } from "@/lib/api";

export interface InstructorMonthlyTrend {
  month: string;
  label: string;
  newEnrollments: number;
  completedCount: number;
  revenue: number;
  completionRate: number;
}

export interface InstructorAnalyticsSummary {
  totalStudents: number;
  newStudentsThisMonth: number;
  totalRevenue: number;
  revenueThisMonth: number;
  averageCompletionRate: number;
  totalCertificates: number;
  totalCompletedLessons: number;
}

export interface InstructorCoursePerformance {
  courseId: string;
  courseTitle: string;
  courseStatus: "DRAFT" | "PUBLISHED" | "ARCHIVED";
  price: number;
  studentCount: number;
  completedStudentsCount: number;
  completionRate: number;
  totalLessons: number;
  revenue: number;
  averageRating: number;
  reviewCount: number;
}

export interface InstructorAtRiskStudent {
  studentId: string;
  studentName: string;
  studentEmail: string;
  courseId: string;
  courseTitle: string;
  statusBadge: string;
  primaryFactorLabel: string;
  daysSinceLastActivity?: number;
  enrolledAt: string;
  support?: InstructorEarlySupport;
  /** Legacy fields kept for older overview responses during the backend rollout. */
  riskLevel?: "HIGH" | "MEDIUM" | "LOW" | string;
  badgeColor?: "rose" | "amber" | "emerald" | string;
  completionProbabilityPercentage?: number;
  primaryFactor?: string;
  daysInactive?: number;
  actionHref?: string;
}

export type EarlySupportStatus = "NOT_SENT" | "REMINDED" | "RETURNED";
export type EarlySupportEmailStatus = "UNAVAILABLE" | "READY" | "QUEUED" | "SENT" | "FAILED";

export interface InstructorEarlySupport {
  status: EarlySupportStatus;
  emailStatus: EarlySupportEmailStatus;
  remindedAt: string | null;
  returnedAt: string | null;
  nextAllowedAt: string | null;
  canSend: boolean;
}

export interface EarlySupportPreview {
  subject: string;
  message: string;
  lessonTitle: string;
  previewId: string;
  support: InstructorEarlySupport;
}

export interface InstructorAnalyticsOverview {
  summary: InstructorAnalyticsSummary;
  monthlyTrends: InstructorMonthlyTrend[];
  coursePerformances: InstructorCoursePerformance[];
  atRiskStudents?: InstructorAtRiskStudent[];
}

export async function fetchInstructorAnalyticsOverview(
  accessToken?: string | null,
  courseId?: string,
): Promise<InstructorAnalyticsOverview> {
  const query = courseId ? `?courseId=${encodeURIComponent(courseId)}` : "";
  return apiRequest<InstructorAnalyticsOverview>(`/instructor/analytics/overview${query}`, {
    accessToken,
  });
}

function earlySupportPath(courseId: string, studentId: string): string {
  return `/instructor/analytics/courses/${encodeURIComponent(courseId)}/students/${encodeURIComponent(studentId)}/early-support`;
}

export async function fetchEarlySupportPreview(
  accessToken: string,
  courseId: string,
  studentId: string,
): Promise<EarlySupportPreview> {
  return apiRequest<EarlySupportPreview>(earlySupportPath(courseId, studentId), { accessToken });
}

export async function sendEarlySupportReminder(
  accessToken: string,
  courseId: string,
  studentId: string,
  previewId: string,
): Promise<InstructorEarlySupport> {
  return apiRequest<InstructorEarlySupport>(earlySupportPath(courseId, studentId), {
    accessToken,
    method: "POST",
    body: { approved: true, previewId },
  });
}
