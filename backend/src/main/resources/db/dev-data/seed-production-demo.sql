-- Idempotent demo seed data for EduAlto LMS (safe to mix with existing production data).
-- Attaches courses, assessments, learning data, discussions, reviews, notifications, and certificates
-- directly to existing demo accounts (instructor@edualto.vn, student@edualto.vn, admin@edualto.vn).

-- 1. Four Text/Quiz-based Courses owned by instructor@edualto.vn (no video upload required)
INSERT INTO courses (id, instructor_id, title, slug, tagline, description, price, original_price, level, language, status, created_at, updated_at, published_at)
SELECT
    v.id, u.id, v.title, v.slug, v.tagline, v.description, v.price, v.original_price, v.level, 'vi', 'PUBLISHED',
    NOW() - (v.days_ago || ' days')::interval, NOW(), NOW() - ((v.days_ago - 2) || ' days')::interval
FROM users u
CROSS JOIN (VALUES
    ('c2000000-0000-0000-0000-000000000001'::uuid, 'Kỹ năng Giải quyết Vấn đề & Tư duy Hệ thống', 'ky-nang-giai-quyet-van-de-tu-duy-he-thong-demo', 'Phương pháp phân tích bài toán phức tạp và ra quyết định hiệu quả', 'Khóa học miễn phí giúp bạn rèn luyện tư duy hệ thống, chia nhỏ vấn đề, đặt câu hỏi đúng và thiết kế giải pháp bền vững.', 0, 0, 'BEGINNER', 45),
    ('c2000000-0000-0000-0000-000000000002'::uuid, 'Clean Code & Thiết kế Kiến trúc Phần mềm', 'clean-code-thiet-ke-kien-truc-phan-mem-demo', 'Viết mã nguồn dễ đọc, dễ bảo trì và áp dụng nguyên lý SOLID', 'Tổng hợp các nguyên tắc đặt tên, tách hàm, xử lý ngoại lệ, thiết kế module và kiểm thử tự động cho kỹ sư phần mềm.', 399000, 790000, 'INTERMEDIATE', 35),
    ('c2000000-0000-0000-0000-000000000003'::uuid, 'Lập trình TypeScript & React Hiện đại', 'lap-trinh-typescript-react-hien-dai-demo', 'Làm chủ Type System, Custom Hooks và tối ưu hiệu năng React', 'Xây dựng ứng dụng frontend an toàn kiểu dữ liệu với TypeScript, quản lý state mạch lạc và kiểm thử component.', 499000, 990000, 'INTERMEDIATE', 25),
    ('c2000000-0000-0000-0000-000000000004'::uuid, 'Git, GitHub & Quy trình Làm việc Nhóm Chuẩn', 'git-github-quy-trinh-lam-viec-nhom-demo', 'Branching strategy, Pull Request, Code Review và xử lý Conflict', 'Khóa học thực hành giúp bạn tự tin làm việc nhóm với Git Flow, Conventional Commits và CI/CD cơ bản.', 0, 0, 'BEGINNER', 15)
) AS v(id, title, slug, tagline, description, price, original_price, level, days_ago)
WHERE u.email = 'instructor@edualto.vn'
ON CONFLICT (id) DO NOTHING;

-- 2. Sections for the 4 courses
INSERT INTO sections (id, course_id, title, position, created_at, updated_at)
SELECT v.id, c.id, v.title, v.position, NOW(), NOW()
FROM courses c
JOIN (VALUES
    ('a2000000-0000-0000-0000-000000000101'::uuid, 'c2000000-0000-0000-0000-000000000001'::uuid, 'Chương 1: Nền tảng Tư duy Hệ thống', 1),
    ('a2000000-0000-0000-0000-000000000102'::uuid, 'c2000000-0000-0000-0000-000000000001'::uuid, 'Chương 2: Phân tích & Ra quyết định', 2),
    ('a2000000-0000-0000-0000-000000000201'::uuid, 'c2000000-0000-0000-0000-000000000002'::uuid, 'Chương 1: Nguyên lý Clean Code', 1),
    ('a2000000-0000-0000-0000-000000000202'::uuid, 'c2000000-0000-0000-0000-000000000002'::uuid, 'Chương 2: Áp dụng SOLID vào Thực tế', 2),
    ('a2000000-0000-0000-0000-000000000301'::uuid, 'c2000000-0000-0000-0000-000000000003'::uuid, 'Chương 1: TypeScript Nâng cao', 1),
    ('a2000000-0000-0000-0000-000000000401'::uuid, 'c2000000-0000-0000-0000-000000000004'::uuid, 'Chương 1: Git Cơ bản & Branching', 1)
) AS v(id, course_id, title, position) ON c.id = v.course_id
ON CONFLICT (id) DO NOTHING;

-- 3. Text & Quiz Lessons (no video upload required)
INSERT INTO lessons (id, section_id, title, lesson_type, position, duration_seconds, is_preview, status, created_at, updated_at)
SELECT v.id, s.id, v.title, v.lesson_type, v.position, v.duration_seconds, v.is_preview, 'PUBLISHED', NOW(), NOW()
FROM sections s
JOIN (VALUES
    ('b2000000-0000-0000-0000-000000000101'::uuid, 'a2000000-0000-0000-0000-000000000101'::uuid, 'Bài 1: Nhận diện gốc rễ vấn đề với 5 Whys', 'TEXT', 1, 480, true),
    ('b2000000-0000-0000-0000-000000000102'::uuid, 'a2000000-0000-0000-0000-000000000101'::uuid, 'Bài 2: Kiểm tra nhanh Tư duy Hệ thống', 'QUIZ', 2, 300, false),
    ('b2000000-0000-0000-0000-000000000103'::uuid, 'a2000000-0000-0000-0000-000000000102'::uuid, 'Bài 3: Ma trận Eisenhower & Ưu tiên công việc', 'TEXT', 1, 540, false),
    ('b2000000-0000-0000-0000-000000000201'::uuid, 'a2000000-0000-0000-0000-000000000201'::uuid, 'Bài 1: Đặt tên biến, hàm và class rõ nghĩa', 'TEXT', 1, 600, true),
    ('b2000000-0000-0000-0000-000000000202'::uuid, 'a2000000-0000-0000-0000-000000000202'::uuid, 'Bài 2: Quiz Nguyên lý SOLID & Clean Code', 'QUIZ', 1, 420, false),
    ('b2000000-0000-0000-0000-000000000301'::uuid, 'a2000000-0000-0000-0000-000000000301'::uuid, 'Bài 1: Generics, Utility Types & Type Narrowing', 'TEXT', 1, 720, true),
    ('b2000000-0000-0000-0000-000000000302'::uuid, 'a2000000-0000-0000-0000-000000000301'::uuid, 'Bài 2: Quiz TypeScript Type System', 'QUIZ', 2, 360, false),
    ('b2000000-0000-0000-0000-000000000401'::uuid, 'a2000000-0000-0000-0000-000000000401'::uuid, 'Bài 1: Git Rebase vs Merge & Conventional Commits', 'TEXT', 1, 500, true)
) AS v(id, section_id, title, lesson_type, position, duration_seconds, is_preview) ON s.id = v.section_id
ON CONFLICT (id) DO NOTHING;

-- 4. Quizzes, Questions & Options
INSERT INTO quizzes (id, lesson_id, passing_score, created_at)
SELECT v.id, l.id, v.passing_score, NOW()
FROM lessons l
JOIN (VALUES
    ('d4000000-0000-0000-0000-000000000102'::uuid, 'b2000000-0000-0000-0000-000000000102'::uuid, 70.00),
    ('d4000000-0000-0000-0000-000000000202'::uuid, 'b2000000-0000-0000-0000-000000000202'::uuid, 75.00),
    ('d4000000-0000-0000-0000-000000000302'::uuid, 'b2000000-0000-0000-0000-000000000302'::uuid, 70.00)
) AS v(id, lesson_id, passing_score) ON l.id = v.lesson_id
ON CONFLICT (id) DO NOTHING;

INSERT INTO quiz_questions (id, quiz_id, prompt, position)
SELECT v.id, q.id, v.prompt, v.position
FROM quizzes q
JOIN (VALUES
    ('d5000000-0000-0000-0000-000000000101'::uuid, 'd4000000-0000-0000-0000-000000000102'::uuid, 'Mục tiêu chính của kỹ thuật 5 Whys là gì?', 1),
    ('d5000000-0000-0000-0000-000000000201'::uuid, 'd4000000-0000-0000-0000-000000000202'::uuid, 'Chữ S trong nguyên lý SOLID đại diện cho nguyên tắc nào?', 1),
    ('d5000000-0000-0000-0000-000000000301'::uuid, 'd4000000-0000-0000-0000-000000000302'::uuid, 'Utility Type nào trong TypeScript dùng để biến tất cả thuộc tính thành optional?', 1)
) AS v(id, quiz_id, prompt, position) ON q.id = v.quiz_id
ON CONFLICT (id) DO NOTHING;

INSERT INTO quiz_options (id, question_id, label, is_correct, position)
SELECT v.id, qq.id, v.label, v.is_correct, v.position
FROM quiz_questions qq
JOIN (VALUES
    ('d6000000-0000-0000-0000-000000000101'::uuid, 'd5000000-0000-0000-0000-000000000101'::uuid, 'Tìm ra nguyên nhân gốc rễ của sự cố thay vì chỉ xử lý triệu chứng', true, 1),
    ('d6000000-0000-0000-0000-000000000102'::uuid, 'd5000000-0000-0000-0000-000000000101'::uuid, 'Phân công trách nhiệm cá nhân khi xảy ra lỗi', false, 2),
    ('d6000000-0000-0000-0000-000000000201'::uuid, 'd5000000-0000-0000-0000-000000000201'::uuid, 'Single Responsibility Principle (Mỗi class/module chỉ có một lý do để thay đổi)', true, 1),
    ('d6000000-0000-0000-0000-000000000202'::uuid, 'd5000000-0000-0000-0000-000000000201'::uuid, 'Static Typing Principle (Ép kiểu tĩnh toàn bộ biến)', false, 2),
    ('d6000000-0000-0000-0000-000000000301'::uuid, 'd5000000-0000-0000-0000-000000000301'::uuid, 'Partial<T>', true, 1),
    ('d6000000-0000-0000-0000-000000000302'::uuid, 'd5000000-0000-0000-0000-000000000301'::uuid, 'Required<T>', false, 2)
) AS v(id, question_id, label, is_correct, position) ON qq.id = v.question_id
ON CONFLICT (id) DO NOTHING;

-- 5. Assignments for instructor@edualto.vn's courses
INSERT INTO assignments (id, course_id, instructor_id, title, description, due_at, max_score, status, created_at, updated_at, published_at)
SELECT v.id, c.id, c.instructor_id, v.title, v.description, NOW() + interval '14 days', 100.00, 'PUBLISHED', NOW(), NOW(), NOW()
FROM courses c
JOIN (VALUES
    ('f1000000-0000-0000-0000-000000000101'::uuid, 'c2000000-0000-0000-0000-000000000002'::uuid, 'Bài tập 1: Refactor đoạn code xử lý đơn hàng theo SOLID', 'Tách logic tính giảm giá, gửi email và lưu DB ra khỏi Controller thành các service đơn nhiệm.'),
    ('f1000000-0000-0000-0000-000000000102'::uuid, 'c2000000-0000-0000-0000-000000000003'::uuid, 'Bài tập 1: Xây dựng Custom Hook useDebounce với TypeScript', 'Viết hook useDebounce<T>(value: T, delay: number) kèm unit test với Vitest.')
) AS v(id, course_id, title, description) ON c.id = v.course_id
ON CONFLICT (id) DO NOTHING;

-- 6. Enrollments for student@edualto.vn
INSERT INTO enrollments (id, student_id, course_id, status, enrolled_at, created_at, updated_at)
SELECT v.id, u.id, c.id, v.status, NOW() - (v.days_ago || ' days')::interval, NOW(), NOW()
FROM users u
CROSS JOIN (VALUES
    ('e3000000-0000-0000-0000-000000000001'::uuid, 'c2000000-0000-0000-0000-000000000001'::uuid, 'COMPLETED', 30),
    ('e3000000-0000-0000-0000-000000000002'::uuid, 'c2000000-0000-0000-0000-000000000002'::uuid, 'ACTIVE', 14),
    ('e3000000-0000-0000-0000-000000000003'::uuid, 'c2000000-0000-0000-0000-000000000003'::uuid, 'ACTIVE', 7)
) AS v(id, course_id, status, days_ago)
JOIN courses c ON c.id = v.course_id
WHERE u.email = 'student@edualto.vn'
ON CONFLICT DO NOTHING;

-- 7. Certificate for student@edualto.vn on completed course
INSERT INTO certificates (id, student_id, course_id, enrollment_id, certificate_number, student_name, course_title, instructor_name, issued_at, created_at)
SELECT
    'c3000000-0000-0000-0000-000000000001'::uuid,
    e.student_id,
    e.course_id,
    e.id,
    'EDUALTO-DEMO-2026-0001',
    s.full_name,
    c.title,
    i.full_name,
    NOW() - interval '5 days',
    NOW() - interval '5 days'
FROM enrollments e
JOIN users s ON s.id = e.student_id
JOIN courses c ON c.id = e.course_id
JOIN users i ON i.id = c.instructor_id
WHERE s.email = 'student@edualto.vn'
  AND c.id = 'c2000000-0000-0000-0000-000000000001'::uuid
ON CONFLICT DO NOTHING;

-- 8. Learning Notes & Saved Lessons for student@edualto.vn
INSERT INTO learning_notes (id, user_id, lesson_id, title, content, video_second, created_at, updated_at)
SELECT v.id, u.id, l.id, v.title, v.content, NULL, NOW() - interval '3 days', NOW() - interval '3 days'
FROM users u
CROSS JOIN (VALUES
    ('f2000000-0000-0000-0000-000000000101'::uuid, 'b2000000-0000-0000-0000-000000000101'::uuid, 'Ghi chú về 5 Whys', 'Luôn hỏi "Tại sao" ít nhất 5 lần để tránh dừng lại ở nguyên nhân bề mặt.'),
    ('f2000000-0000-0000-0000-000000000102'::uuid, 'b2000000-0000-0000-0000-000000000201'::uuid, 'Quy tắc đặt tên hàm', 'Tên hàm nên bắt đầu bằng động từ rõ nghĩa: calculateTotal, fetchUserProfile.')
) AS v(id, lesson_id, title, content)
JOIN lessons l ON l.id = v.lesson_id
WHERE u.email = 'student@edualto.vn'
ON CONFLICT (id) DO NOTHING;

INSERT INTO saved_lessons (id, user_id, lesson_id, created_at)
SELECT v.id, u.id, l.id, NOW() - interval '2 days'
FROM users u
CROSS JOIN (VALUES
    ('f3000000-0000-0000-0000-000000000101'::uuid, 'b2000000-0000-0000-0000-000000000101'::uuid),
    ('f3000000-0000-0000-0000-000000000102'::uuid, 'b2000000-0000-0000-0000-000000000201'::uuid),
    ('f3000000-0000-0000-0000-000000000103'::uuid, 'b2000000-0000-0000-0000-000000000301'::uuid)
) AS v(id, lesson_id)
JOIN lessons l ON l.id = v.lesson_id
WHERE u.email = 'student@edualto.vn'
ON CONFLICT (user_id, lesson_id) DO NOTHING;

-- 9. Discussions & Comments between student@edualto.vn and instructor@edualto.vn
INSERT INTO discussions (id, course_id, lesson_id, author_id, title, body, video_timestamp_seconds, status, created_at, updated_at)
SELECT
    'f4000000-0000-0000-0000-000000000101'::uuid,
    'c2000000-0000-0000-0000-000000000001'::uuid,
    l.id,
    u.id,
    'Khi nào nên dừng lại ở bước 3 hoặc 4 thay vì đủ 5 lần?',
    'Thầy cho em hỏi nếu ở bước thứ 3 đã tìm ra lỗi quy trình rõ ràng thì có cần cố hỏi thêm 2 lần nữa không ạ?',
    NULL,
    'RESOLVED',
    NOW() - interval '5 days',
    NOW() - interval '4 days'
FROM users u
JOIN lessons l ON l.id = 'b2000000-0000-0000-0000-000000000101'::uuid
WHERE u.email = 'student@edualto.vn'
ON CONFLICT (id) DO NOTHING;

INSERT INTO discussion_comments (id, discussion_id, author_id, parent_comment_id, body, created_at, updated_at)
SELECT
    'f5000000-0000-0000-0000-000000000101'::uuid,
    d.id,
    u.id,
    NULL,
    'Con số 5 chỉ là gợi ý trung bình. Khi bạn đã chạm tới nguyên nhân mà mình có thể hành động để ngăn lỗi lặp lại thì có thể dừng nhé.',
    NOW() - interval '4 days',
    NOW() - interval '4 days'
FROM users u
JOIN discussions d ON d.id = 'f4000000-0000-0000-0000-000000000101'::uuid
WHERE u.email = 'instructor@edualto.vn'
ON CONFLICT (id) DO NOTHING;

-- 10. Course Reviews from student@edualto.vn
INSERT INTO course_reviews (id, student_id, course_id, rating, comment, status, created_at, updated_at)
SELECT v.id, u.id, c.id, v.rating, v.comment, 'PUBLISHED', NOW() - interval '3 days', NOW() - interval '3 days'
FROM users u
CROSS JOIN (VALUES
    ('f7000000-0000-0000-0000-000000000101'::uuid, 'c2000000-0000-0000-0000-000000000001'::uuid, 5, 'Khóa học ngắn gọn, dễ hiểu và áp dụng được ngay vào công việc hằng ngày.'),
    ('f7000000-0000-0000-0000-000000000102'::uuid, 'c2000000-0000-0000-0000-000000000002'::uuid, 5, 'Ví dụ refactor theo SOLID rất thực tế, giúp code sạch hơn hẳn.')
) AS v(id, course_id, rating, comment)
JOIN courses c ON c.id = v.course_id
WHERE u.email = 'student@edualto.vn'
ON CONFLICT DO NOTHING;

-- 11. Notifications for student, instructor, and admin
INSERT INTO notifications (id, recipient_id, type, title, message, link_url, read_at, created_at)
SELECT v.id, u.id, v.type, v.title, v.message, v.link_url, NULL, NOW() - interval '1 day'
FROM users u
JOIN (VALUES
    ('f6000000-0000-0000-0000-000000000101'::uuid, 'student@edualto.vn', 'COURSE_UPDATE', 'Chào mừng bạn đến với EduAlto', 'Khám phá 4 khóa học mới về Tư duy Hệ thống, Clean Code, TypeScript và Git.', '/courses'),
    ('f6000000-0000-0000-0000-000000000102'::uuid, 'instructor@edualto.vn', 'DISCUSSION_REPLY', 'Học viên vừa đặt câu hỏi mới', 'Bạn có câu hỏi mới trong bài học Nhận diện gốc rễ vấn đề với 5 Whys.', '/instructor'),
    ('f6000000-0000-0000-0000-000000000103'::uuid, 'admin@edualto.vn', 'SYSTEM', 'Hệ thống đã sẵn sàng kiểm thử', 'Dữ liệu mẫu cho các vai trò Admin, Instructor và Student đã được đồng bộ.', '/admin')
) AS v(id, email, type, title, message, link_url) ON u.email = v.email
ON CONFLICT (id) DO NOTHING;
