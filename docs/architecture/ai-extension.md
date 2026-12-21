# AI Extension Architecture

AI trong EduAlto là extension của LMS, không phải dependency bắt buộc của core LMS.

## Goals

- Phân tích kỹ năng học viên.
- Gợi ý khóa học, bài học, tài liệu hoặc hoạt động học tiếp theo.
- Giải thích lý do gợi ý bằng dữ liệu minh bạch.
- Lưu version model và metadata để audit.

## Authoring import and grounded assistant

The `ai` module provides generation through `AiGenerationClient`. The backend selects either Gemini or Meta Model API for all enabled features.

- An instructor uploads a legacy Word DOC, DOCX or text PDF and supplies education level, subject, grade and optional curriculum context. A bounded worker extracts source text and requests a curriculum draft from the configured provider and validates it locally. A persisted job exposes progress over REST polling. Applying a reviewed draft appends chapters and TEXT lessons through `CourseStructureService` in one transaction; lessons remain DRAFT. The apply operation is idempotent.
- Alto Bot retrieves relevant course metadata and lesson text using PostgreSQL full-text search before generation. Visitors only receive curated public platform information. Authenticated users can retrieve public course descriptions; lesson bodies require active enrollment, a published preview lesson, or course ownership. Source links are constructed on the server and returned with the answer. Draft imports only become retrievable after the instructor applies them, and only their owner can retrieve unpublished lesson bodies.
- Quiz drafts use lexical retrieval over instructor material. The backend checks question count, answer options and the single correct answer before instructor review.
- The backend calls the selected provider over HTTPS. `AI_ENABLED=false` or a missing API key disables provider calls without affecting core LMS functions. One concurrent provider call, configurable request budgets, bounded input/output and timeouts limit usage per process. Meta uses a separately configured model per feature and never switches models on a rate limit. No local LLM or GPU is required.
- File and retrieved text are untrusted data. Prompts prohibit following embedded instructions; generated content is validated and encoded before persistence. JSON Schema controls format, not factual or legal correctness.
- The curated education reference catalog records a verification date and official sources. A deterministic selector maps level/subject/grade/school year to curriculum, assessment and lesson-plan guidance before generation. Textbook names remain optional extraction hints and do not affect the selected rules. The catalog retains textbook policy facts for explicit chatbot questions. It handles the2025 subject-specific amendment and separates university/vocational programs from general education. Institution-specific curricula and regulation completeness still require review. Mapping supplies references, not a compliance certificate; future catalog updates must check effective dates and superseded documents.

The API key belongs only in backend environment variables or GitHub Actions secrets. Free Tier documents/prompts may be used by Google to improve products. Subscription plans for Gemini Apps are separate from API project billing.

See [provider activation, quotas and rollback](../deployment/model-api.md) and [Gemini configuration](../deployment/gemini-ai.md).

## Current learner analytics

The `analytics` module computes [topic evidence](../api/api-design.md#analytics) with SQL and deterministic thresholds for each enrolled student. Advice is opt-in. Only topic positions and aggregate counts reach the provider, and a local suggestion is available if generation fails. Generated text cannot change grades, completion or certificates. The existing completion prediction and the offline ML pipeline are separate from this feature.

## Non-goals in foundation

- Không implement AI model.
- Không tự host hoặc huấn luyện model. Provider calls are opt-in through the AI configuration.
- Không hard-code AI logic trong CourseService hoặc LearningProgressService.

## Proposed recommendation data flow

```mermaid
sequenceDiagram
  participant LMS as Core LMS
  participant Signals as Learning Signals
  participant AI as AI Analysis Module
  participant Rec as Recommendation Engine
  participant Student as Student
  LMS->>Signals: Emit enrollment/progress/quiz/assignment signals
  Signals->>AI: Aggregate learner behavior
  AI->>AI: Build learner skill profile
  AI->>Rec: Request recommendations
  Rec-->>LMS: Store recommendations with reasons
  LMS-->>Student: Show recommended learning activities
```

## Boundaries

Core modules emit learning signals. AI module consumes signals asynchronously or through scheduled jobs. Course, lesson and learning services must not depend on AI services directly.

## Proposed recommendation tables

- `skills`
- `skill_categories`
- `learner_skills`
- `skill_assessments`
- `learning_signals`
- `recommendations`
- `recommendation_items`
- `recommendation_reasons`
- `ai_model_versions`

## Failure behavior

If AI module is unavailable:

- Course browsing works.
- Lesson learning works.
- Quiz/assignment works.
- Topic evidence remains visible. The AI advice button is hidden when disabled. A failed generation request falls back to local guidance.

## Privacy and safety

- Store only learning data needed for recommendation quality.
- Keep model input/output metadata auditable.
- Do not expose raw model prompts or sensitive learner data in frontend.
- Add opt-out policy before production if AI becomes user-facing.
