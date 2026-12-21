# Local Authentication Flow

Tài liệu này mô tả cách chạy và kiểm thử vertical slice xác thực RUN #4 ở local. Không ghi credential thật vào tài liệu, commit hoặc log.

## Frontend flow

Frontend gọi backend qua `NEXT_PUBLIC_API_BASE_URL`, mặc định:

```text
http://localhost:8080/api/v1
```

Các màn hình public:

- `/login`: đăng nhập bằng email và mật khẩu.
- `/register`: tạo tài khoản học viên.
- `/verify-email`: nhập OTP 6 chữ số để kích hoạt tài khoản.
- `/forgot-password`: yêu cầu OTP đặt lại mật khẩu.
- `/reset-password`: xác thực OTP reset và đặt mật khẩu mới.

Màn hình yêu cầu đăng nhập:

- `/profile`: hiển thị và cập nhật họ tên từ `GET /api/v1/me` và `PUT /api/v1/me`.

Backend đặt refresh token trong cookie `edualto.refresh` có `HttpOnly` và `Path=/api/v1/auth`. Cơ sở dữ liệu lưu giá trị đã băm. Mỗi lần làm mới hợp lệ đều thu hồi bản cũ và phát cookie mới trong giao dịch có khóa dòng. Access JWT nằm trong bộ nhớ của tab. Giá trị mặc định là 15 phút với `JWT_ACCESS_TOKEN_TTL_MINUTES` và 14 ngày với `REFRESH_TOKEN_TTL_DAYS`. Đối chiếu cấu hình đang dùng khi chẩn đoán, vì thời điểm xảy ra lỗi chưa xác định được TTL.

Ứng dụng dùng `credentials: "include"` và bắt đầu làm mới khi cần token còn tối đa 30 giây. Các yêu cầu trong một tab dùng chung lượt làm mới. Khi trình duyệt hỗ trợ, Web Locks tuần tự hóa thao tác giữa các tab và BroadcastChannel đồng bộ phiên. Không lưu mã truy cập vào Web Storage. Chỉ lưu thông báo đăng xuất tạm thời khi thiếu BroadcastChannel và mã bài đang học theo người dùng, khóa học trong sessionStorage.

Yêu cầu dùng access token nhận 401 có thể thử lại một lần sau khi làm mới đúng tài khoản. 401 của refresh yêu cầu đăng nhập lại. Sau 15 giây chờ gia hạn, trình duyệt hủy yêu cầu để nhả khóa dùng chung giữa các tab. Nếu hết thời gian chờ, mất mạng hoặc API gia hạn trả 403, 429 hay 5xx, trang hiện tại vẫn giữ trạng thái và cho phép thử lại. 403 của nội dung cần kiểm tra quyền truy cập. Không ghi hoặc chụp token, cookie hay hash trong log.

Khi cập nhật backend, giữ ổn định `JWT_SECRET`, issuer, DB và phạm vi cookie. Với HTTPS khác site, đối chiếu `AUTH_COOKIE_SECURE=true`, `AUTH_COOKIE_SAME_SITE=None`, `AUTH_COOKIE_DOMAIN=` nếu chỉ host API cần nhận cookie và `CORS_ALLOWED_ORIGINS` trùng origin frontend gồm scheme và port. Chính sách chặn cookie bên thứ ba của trình duyệt vẫn có thể ngăn gửi cookie. Với HTTP local cùng site, dùng cùng hostname cho hai dịch vụ, `AUTH_COOKIE_SECURE=false` và `AUTH_COOKIE_SAME_SITE=Lax`. Tham khảo [Set-Cookie](https://developer.mozilla.org/en-US/docs/Web/HTTP/Reference/Headers/Set-Cookie) và [CORS](https://developer.mozilla.org/en-US/docs/Web/HTTP/Guides/CORS).

### Kiểm tra phiên bằng dữ liệu mẫu

1. Chỉ ở local, đặt `JWT_ACCESS_TOKEN_TTL_MINUTES=5` để tạo một chu kỳ dễ quan sát. Mở cùng một khóa ở hai tab. Chọn bài thứ hai, tải lại trang, chờ qua hạn rồi thực hiện thao tác cần đăng nhập. Xác nhận vẫn ở đúng bài và không có vòng lặp refresh.
2. Mô phỏng mất kết nối ở bước làm mới. Kiểm tra nút **Thử lại** và thao tác sau khi kết nối trở lại. Xác nhận 403 do thiếu quyền không đăng xuất người học.
3. Thu hồi phiên mẫu ở backend, tải lại trang và xác nhận 401 của refresh chuyển đến đăng nhập kèm `next`. Đăng nhập lại đúng tài khoản để trở về bài đã chọn. Chỉ kiểm tra mã trạng thái và thuộc tính cookie.

## Backend APIs

Các endpoint đã dùng trong flow:

- `POST /api/v1/auth/register`
- `POST /api/v1/auth/verify-email`
- `POST /api/v1/auth/resend-verification`
- `POST /api/v1/auth/login`
- `POST /api/v1/auth/refresh`
- `POST /api/v1/auth/logout`
- `POST /api/v1/auth/forgot-password`
- `POST /api/v1/auth/verify-reset-otp`
- `POST /api/v1/auth/reset-password`
- `GET /api/v1/me`
- `PUT /api/v1/me`

## Gmail SMTP configuration

Local email delivery uses Gmail SMTP with Google App Password through environment variables only.

Required variables:

```text
MAIL_HOST=smtp.gmail.com
MAIL_PORT=587
MAIL_USERNAME=your-email@gmail.com
MAIL_PASSWORD=your-google-app-password
MAIL_FROM=your-email@gmail.com
```

Security rules:

- Do not commit `.env`.
- Do not place the real app password in `.env.example`, README, Dockerfile or `docker-compose.yml`.
- Do not expose mail credentials to frontend variables.
- Do not log OTP values, passwords, JWTs or refresh tokens.

## Manual local test flow

1. Start PostgreSQL and Redis.
2. Start backend with PostgreSQL, Redis, JWT and Gmail SMTP environment variables.
3. Start frontend.
4. Register a new account.
5. Open the real Gmail verification email and enter the OTP.
6. Log in.
7. Visit `/profile` and confirm `GET /api/v1/me` works.
8. Refresh the browser and confirm the session is restored.
9. Logout and confirm protected user UI is no longer accessible.
10. Log in again.
11. Request forgot password OTP.
12. Open the real Gmail reset email.
13. Enter OTP and set a new password.
14. Log in with the new password.
15. Confirm `/profile` still returns the current user.

Database checks should inspect counts/statuses only. Do not print token hashes or OTP hashes in reports.
