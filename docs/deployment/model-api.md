# Chọn nhà cung cấp AI cho EduAlto

Backend dùng chung một nhà cung cấp tại một thời điểm. Mặc định `AI_ENABLED=false` và `AI_PROVIDER=gemini`. Tính năng tổng hợp theo chủ đề và các câu hỏi video do giảng viên duyệt hoạt động độc lập với dịch vụ AI.

## Kiểm tra trước khi bật

EduAlto tích hợp [Meta Model API](https://dev.meta.ai/help/about-model-api/llama-and-model-api) qua [Chat Completions](https://dev.meta.ai/docs/cookbook/quickstart-chat-completions). Chọn đúng team và project trong bảng điều khiển Meta. Kiểm tra quyền dùng model, hạn mức, số dư khả dụng, hạn sử dụng và điều kiện của khoản cấp trước khi tạo khóa cho backend. Việc nhìn thấy tên model hay số dư trên màn hình chưa xác nhận một API key cụ thể được sử dụng khoản đó. [Cách tính phí Model API](https://dev.meta.ai/help/billing/api-bill) và [gói Muse Code](https://dev.meta.ai/help/subscriptions/what-is-a-muse-code-subscription) có phạm vi riêng. Không chuyển khóa hoặc mặc định dùng chung hạn mức với Llama API hay dịch vụ khác.

| Chức năng | Biến riêng cho Meta | Mặc định | Giới hạn đầu ra mỗi lượt |
| --- | --- | --- | --- |
| Alto Bot | `META_CHAT_MODEL` | `muse-ember-1.1` | 768 token |
| Tạo bản nháp quiz | `META_QUIZ_MODEL` | `muse-spark-1.3` | 600 + 500 × số câu, tối đa 20 câu |
| Nhập kế hoạch bài dạy | `META_IMPORT_MODEL` | `muse-spark-1.3` | 16.000 token |
| Gợi ý ôn tập theo yêu cầu | `META_INSIGHTS_MODEL` | `muse-ember-1.1` | 650 token |

[Ember](https://dev.meta.ai/docs/muse-ember) và [Spark](https://dev.meta.ai/docs/muse-spark) hỗ trợ [đầu ra có cấu trúc](https://dev.meta.ai/docs/structured-output). Adapter gửi văn bản với `reasoning_effort=low`, `max_completion_tokens` và `response_format.json_schema.strict=true`. Không khai báo công cụ tìm kiếm web. Địa chỉ gốc chỉ nhận `https://api.meta.ai/v1` để khóa chỉ tới máy chủ dự kiến. Phản hồi bị từ chối, bị cắt hoặc sai dạng JSON không được sử dụng. Hãy kiểm tra [giá và giới hạn theo team, theo model](https://dev.meta.ai/docs/pricing-rate-limits) trước khi bật.

Theo [bảng giá Standard của Meta](https://dev.meta.ai/docs/pricing-rate-limits) ngày 20/12/2026, mỗi triệu token đầu vào chưa lưu đệm và đầu ra lần lượt có giá 0,07 USD và 0,35 USD với Ember 1.1, 1,25 USD và 4,25 USD với Spark 1.3. Hạn mức công bố cho mỗi model là 3.000 yêu cầu và 4 triệu token mỗi phút, tính chung mọi khóa trong cùng team. Kiểm tra lại giá và hạn mức thực tế trước khi vận hành. EduAlto áp dụng thêm giới hạn riêng thấp hơn.

## Cấu hình backend

Chỉ thay các dòng cần thiết trong bản cấu hình **đầy đủ** được bảo vệ. Các giá trị dưới đây dùng để minh họa khi muốn bật Meta. Dòng khóa để trống có chủ đích. Nhập giá trị thật trực tiếp trong kho bí mật phía backend. Không đưa khóa vào Git, chat, log, ảnh chụp màn hình, Vercel, `VITE_*` hoặc `NEXT_PUBLIC_*`.

```dotenv
AI_ENABLED=true
AI_PROVIDER=meta
META_API_KEY=
META_BASE_URL=https://api.meta.ai/v1
META_CHAT_MODEL=muse-ember-1.1
META_INSIGHTS_MODEL=muse-ember-1.1
META_QUIZ_MODEL=muse-spark-1.3
META_IMPORT_MODEL=muse-spark-1.3
AI_INSIGHTS_ENABLED=false
AI_MAX_RETRIES=2
AI_REQUEST_TIMEOUT_SECONDS=90
AI_REQUESTS_PER_MINUTE=6
AI_DAILY_REQUEST_LIMIT=40
AI_MAX_CONTEXT_CHARS=18000
AI_MAX_IMPORT_CHARS=40000
AI_MAX_IMPORT_PAGES=60
```

- Với môi trường cục bộ, chạy Spring từ thư mục `backend` để đọc `../.env` hoặc sử dụng các biến phía dịch vụ `backend` trong [Compose cục bộ](../../docker-compose.yml). Giữ `AI_ENABLED=false` khi chỉ chạy kiểm thử giả lập. Nếu thiếu khóa của provider đã chọn, API tạo sinh trả `AI_NOT_CONFIGURED`. Chào hỏi và một số câu hỏi công khai vẫn có thể được trả lời bằng dữ liệu nội bộ.
- Thời gian chờ tính cho mỗi lần gọi. Mỗi tiến trình chỉ gửi một yêu cầu tại một thời điểm. `AI_MAX_RETRIES` nhận 0–3, dùng chung cho toàn bộ lượt, kể cả đổi model hoặc thử lại schema của Gemini. Với 429, 502, 503 và 504, thời gian chờ tăng dần kèm độ trễ ngẫu nhiên. Nếu `Retry-After` vượt 4 giây hoặc không đọc được, backend dừng thử lại. Meta không tự đổi model hoặc provider khi lỗi. Gemini chỉ đổi theo `GEMINI_FALLBACK_MODELS` sau 429. Đặt `none` để giữ nguyên model.
- Mỗi lần gửi, kể cả lần thử lại, đều tính vào ngân sách phút và ngày UTC của tiến trình. Các bộ đếm được đặt lại khi khởi động lại và không đồng bộ giữa các bản sao. Dùng công cụ quản lý chi phí của nhà cung cấp để kiểm soát hạn mức thực.
- Giới hạn ký tự áp dụng cho đoạn trích truy xuất và văn bản trích xuất. Alto Bot giữ tối đa bốn tin nhắn gần nhất, chỉ gửi nhãn nguồn tạm, tiêu đề và đoạn trích cùng câu hỏi, rồi khôi phục liên kết từ nguồn đã kiểm tra quyền. Quiz dùng các đoạn trích được chọn từ nguồn của giảng viên. Nhập kế hoạch gửi nội dung văn bản đã trích xuất. Chỉ dùng tài liệu được phép chia sẻ, đã loại thông tin nhạy cảm.
- Truy xuất hiện dùng PostgreSQL full-text search và GIN cho hội thoại, cùng xếp hạng từ vựng kiểu BM25 cho quiz. Thay mô hình sinh văn bản không làm thay đổi truy xuất, index hay mô hình dự báo học tập. Luồng này không gọi API embedding hay dịch vụ xếp hạng lại bên ngoài.
- Chỉ bật `AI_INSIGHTS_ENABLED=true` sau khi đã kiểm thử riêng. Trong **Phân tích học tập**, người học chủ động chọn **Nhận gợi ý từ AI**. Máy chủ tính lại bằng chứng theo tài khoản đăng nhập và chỉ gửi số thứ tự cùng các số đếm của tối đa tám chủ đề có từ ba câu hỏi khác nhau. Không gửi định danh, tên, câu trả lời, ghi chú hay nhật ký gốc. Giới hạn một lượt mỗi người trong 60 giây trên mỗi tiến trình. Lỗi dịch vụ trả về gợi ý cơ bản. Điểm, chứng chỉ và nhận xét theo chủ đề đều được tính độc lập với nội dung do AI đề xuất.

## Áp dụng trên hệ thống được mô tả trong repo

[Quy trình CI](../../.github/workflows/ci.yml), [Compose production](../../docker-compose.prod.yml) và [hướng dẫn Lightsail](lightsail.md) dùng máy ảo Lightsail có runner tự quản, Docker Compose chạy backend và Redis, Caddy trên host chuyển tiếp về `127.0.0.1:8080`. Tài liệu ghi PostgreSQL ở Amazon RDS. Kiểm tra lại môi trường thực trước khi triển khai.

1. Chỉ triển khai khi phiên bản đã được duyệt có mặt trên `main`. Chuẩn bị bản cấu hình hiện hành từ nguồn bí mật được quản lý vì GitHub không hiển thị lại giá trị đã lưu. Workflow yêu cầu `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, `JWT_SECRET` và `CORS_ALLOWED_ORIGINS`. Giữ nguyên DB, khóa ký, `JWT_ISSUER`, cookie, CORS, mail, R2 và các tích hợp khác. Xem [kiểm tra phiên đăng nhập](../security/local-authentication-flow.md) trước khi nâng cấp. Không ghi đè một secret đầy đủ bằng riêng khối minh họa trên.
2. Trong GitHub của repo, mở **Settings → Secrets and variables → Actions → Repository secrets → LIGHTSAIL_ENV_FILE → Update**. Cập nhật toàn bộ secret nhiều dòng, mỗi biến xuất hiện một lần theo dạng `KEY=value`, không thêm dấu nháy. Điền `META_API_KEY` tại đây. Workflow hiện không chuyển tiếp một secret `META_API_KEY` riêng. [Hướng dẫn quản lý secret của GitHub](https://docs.github.com/en/actions/how-tos/write-workflows/choose-what-workflows-do/use-secrets).
3. Nếu repo có secret riêng `GEMINI_API_KEY`, workflow luôn ghi `AI_ENABLED=true` và thay nhóm biến Gemini. Nó giữ nguyên `AI_PROVIDER` và các dòng `META_*` của secret nhiều dòng. Khi chọn Meta, backend không dùng khóa Gemini để dự phòng.
4. Thay secret không tự khởi động lại ứng dụng. Khi chủ hệ thống phê duyệt, dùng lượt deploy thông thường của `main` hoặc **Actions → CI → Run workflow → main**. [Chạy workflow thủ công](https://docs.github.com/en/actions/how-tos/manage-workflow-runs/manually-run-a-workflow) sẽ chạy CI và triển khai bản hiện tại của `main` nếu các bước bắt buộc thành công. Workflow tạo image trên GHCR, ghi `$HOME/edualto/.env` với quyền `600`, chạy `docker compose pull backend` rồi [`docker compose up -d --remove-orphans`](https://docs.docker.com/reference/cli/docker/compose/up/) với file và project directory trong `$HOME/edualto`. Chỉ restart container cũ không nạp biến môi trường mới. Flyway áp dụng migration khi backend khởi động. Kiểm tra quy trình sao lưu DB trước khi phát hành phiên bản có migration mới.
5. Kiểm tra `GET /api/v1/health` qua HTTPS. API này chỉ kiểm tra sức khỏe ứng dụng. Có thể đặt `AI_MAX_RETRIES=0` trong lần thử đầu để giới hạn số lượt gọi. Dùng tài khoản thử đã được cấp quyền và dữ liệu mẫu. Chỉ thực hiện các bước gọi model sau khi xác nhận ngân sách. Trong trình sửa quiz, chọn một nguồn ngắn và **Tạo bằng AI** một câu. Kiểm tra đáp án duy nhất và khả năng sửa bản nháp trước khi lưu. Trong Alto Bot, đăng nhập và hỏi chi tiết đặc thù của một bài được phép xem. Đối chiếu nội dung và liên kết nguồn, tránh dùng câu chào để xác minh API. Kiểm tra model trả về và mức dùng ở đúng team mà không ghi lại khóa.
6. Để quay về [Gemini](gemini-ai.md), giữ khóa Gemini hợp lệ, đặt `AI_PROVIDER=gemini`, `AI_ENABLED=true` và `AI_INSIGHTS_ENABLED=false` trong cấu hình đầy đủ, sau đó áp dụng lại bước 4–5. Để tắt toàn bộ tạo sinh, đặt cả hai cờ thành `false` và bảo đảm secret Gemini riêng không ghi đè. Có thể gỡ các khóa không còn dùng khỏi cấu hình sau khi bảo quản theo quy trình quản lý bí mật. Việc đổi provider không đòi hỏi hoàn tác DB hoặc index.
