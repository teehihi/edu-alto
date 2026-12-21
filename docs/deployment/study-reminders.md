# Nhắc học và nhắc hạn tự động

EduAlto tạo lời nhắc theo dữ liệu học tập, không gửi dữ liệu cho mô hình AI:

- Hệ thống kiểm tra mỗi 15 phút sau khi backend chạy ổn định 10 phút.
- Ưu tiên quiz hoặc bài tập đã xuất bản, chưa nộp và còn không quá 24 giờ tới hạn.
- Khoá học còn bài chưa hoàn thành được nhắc một lần cho mỗi đợt không học từ 7 đến dưới 30 ngày. Không quét dồn để đánh thức tài khoản rất cũ.
- Mỗi học viên nhận tối đa một lời nhắc tự động trong 24 giờ. Một bài đã được nhắc không gửi lặp. Hệ thống xác minh tài khoản đang hoạt động, ghi danh có hiệu lực và kiểm tra lại bài đã nộp hoặc quá hạn trước khi gửi email.

Thông báo trong ứng dụng được bật mặc định. Email dùng SMTP hiện có (`MAIL_ENABLED=true` và sender đã cấu hình). Không cần khai báo biến mới; người học có thể tắt email nhắc học ngay ở trang Tổng quan. Ngoại lệ: nếu biến `STUDY_REMINDER_EMAIL_ENABLED` đã được đặt rõ thành `false`, email vẫn tắt.

Công tắc tùy chọn: `STUDY_REMINDER_AUTOMATIC_ENABLED=false` dừng lượt quét tự động; `STUDY_REMINDER_EMAIL_ENABLED=false` tắt riêng email nhắc học, không tắt OTP và không ngăn thông báo trong ứng dụng. Gửi lời nhắc thủ công vẫn cần giảng viên xem trước và duyệt.

Hạn nộp theo lịch khác với số phút làm quiz khi đã bấm Bắt đầu. Quiz chưa đặt hạn không tạo lời nhắc đến hạn.
