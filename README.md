# advisor-ai

Trợ lý tư vấn AI dùng chung cho nhiều doanh nghiệp. Website của doanh nghiệp chỉ hiện khung chat,
gửi câu hỏi lên đây và nhận câu trả lời; tắt dịch vụ này thì website không bị ảnh hưởng.

- Java 25, Spring Boot 4.2, SDK Java chính thức của Anthropic, model `claude-haiku-5-5`.
- Key Claude đọc từ biến môi trường `ANTHROPIC_API_KEY` (trên Google Cloud: secret `anthropic-api-key`).
  Không ghi key vào code, file cấu hình hay git.

## Chạy thử trên máy

```bash
export ANTHROPIC_API_KEY="$(gcloud secrets versions access latest --secret=anthropic-api-key)"
./mvnw spring-boot:run
```

Mở http://localhost:8080 để chat thử (mặc định doanh nghiệp `ddx`, đổi bằng `?tenant=<id>`).

## Thêm hoặc sửa một doanh nghiệp

Mỗi doanh nghiệp là một thư mục trong `src/main/resources/tenants/<id>/`:

| File | Nội dung |
|---|---|
| `tenant.properties` | id, tên, website được phép nhúng (`allowed-origins`), lời chào, số điện thoại, link Zalo |
| `persona.md` | Lời dặn: văn phong, điều bắt buộc, chat mẫu. `{phone}` và `{zalo}` được thay tự động |
| `knowledge/*.md` | Bộ kiến thức, đọc theo thứ tự tên file |

Sửa xong thì chạy lại ứng dụng.

## API

- `GET /api/tenants/{id}`: tên, lời chào, số điện thoại, Zalo để khung chat hiển thị.
- `POST /api/chat/{id}` với `{"messages":[{"role":"user","content":"..."}]}` (gửi cả lịch sử hội thoại,
  server không lưu). Trả về Server-Sent Events: `delta` `{t}` từng đoạn chữ, rồi `done` `{handoff}`
  (true khi nên mời khách nhắn Zalo/gọi) hoặc `error` `{message}`.
- `GET /actuator/health`: kiểm tra dịch vụ còn chạy.

## Thay khóa Claude

Khóa hết hạn thì bot ngừng trả lời, còn `/actuator/health` vẫn báo bình thường. Đổi khóa bằng script, chạy trong
Terminal trên máy đã đăng nhập `gcloud`:

```bash
PROJECT_ID=<project> scripts/doi-khoa-claude.sh kiem-tra   # chỉ đọc và hỏi thử bot
PROJECT_ID=<project> scripts/doi-khoa-claude.sh doi        # nhập khóa mới rồi đổi
```

Lệnh `doi` thử khóa mới với Claude trước, lưu thành phiên bản mới trong Secret Manager, cho dịch vụ dùng đúng
phiên bản đó rồi hỏi thử từng bot. Bot không trả lời thì tự quay lại khóa cũ. Chỉ tắt khóa cũ sau khi script báo xong.
Thêm doanh nghiệp mới thì thêm vào biến `TENANTS` ở đầu script.

## Giới hạn (application.properties, `advisor.limits.*`)

Tối đa 20 tin mỗi lần gửi, 1.000 ký tự mỗi tin, 10 lần/phút mỗi IP, 2.000 lần/ngày mỗi doanh nghiệp.
Chỉ website có trong `allowed-origins` (và `http://localhost:8080` khi chạy thử) được gọi API.
Khi chạy thật đặt `ADVISOR_ALLOW_NO_ORIGIN=false`.
