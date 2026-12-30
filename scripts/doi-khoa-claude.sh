#!/usr/bin/env bash
# Thay khóa Claude (ANTHROPIC_API_KEY) của Advisor AI trên Cloud Run mà không làm chat gián đoạn.
#
#   PROJECT_ID=<project> scripts/doi-khoa-claude.sh kiem-tra   chỉ đọc cấu hình và hỏi thử bot, không đổi gì
#   PROJECT_ID=<project> scripts/doi-khoa-claude.sh doi        nhập khóa mới, thử khóa, đổi, hỏi thử, lỗi thì quay lại
#
# Khóa được nhập ẩn, không ghi ra màn hình, tệp hay lịch sử lệnh. Chạy được với bash 3.2 có sẵn trên macOS.
set -euo pipefail

PROJECT_ID="${PROJECT_ID:-}"
REGION="${REGION:-asia-southeast1}"
SERVICE="${SERVICE:-advisor-ai}"
MODEL="${MODEL:-claude-haiku-5-5}"
# Mỗi doanh nghiệp một cặp id=origin được phép gọi API (xem allowed-origins trong tenant.properties).
TENANTS="${TENANTS:-goldifytech=https://goldifytech.vn ddx=https://ddxpress.vn}"
CLAUDE_URL="${CLAUDE_URL:-https://api.anthropic.com}"
RETRY_WAIT="${RETRY_WAIT:-10}"
NL=$'\n'

ok()   { printf '✓ %s\n' "$*"; }
info() { printf '  %s\n' "$*"; }
die()  { printf '✗ %s\n' "$*" >&2; exit 1; }

run_describe() {
  gcloud run services describe "$SERVICE" --project="$PROJECT_ID" --region="$REGION" "$@"
}

read_config() {
  URL="$(run_describe --format='value(status.url)')" || die "Không đọc được dịch vụ $SERVICE. Kiểm tra PROJECT_ID và quyền gcloud."
  [ -n "$URL" ] || die "Dịch vụ $SERVICE chưa có địa chỉ."

  local env_rows
  env_rows="$(run_describe --flatten='spec.template.spec.containers[].env[]' \
    --format='csv[no-heading,separator="|"](spec.template.spec.containers.env.name,spec.template.spec.containers.env.valueFrom.secretKeyRef.name,spec.template.spec.containers.env.valueFrom.secretKeyRef.key)')"
  SECRET="$(printf '%s\n' "$env_rows" | awk -F'|' '$1=="ANTHROPIC_API_KEY"{print $2; exit}')"
  REF="$(printf '%s\n' "$env_rows" | awk -F'|' '$1=="ANTHROPIC_API_KEY"{print $3; exit}')"
  [ -n "$SECRET" ] && [ -n "$REF" ] || die "ANTHROPIC_API_KEY của $SERVICE không lấy từ Secret Manager. Dừng để không đổi nhầm."

  # "latest" phải đổi ra số, vì sau khi thêm khóa mới thì "latest" không còn là khóa cũ để quay lại.
  OLD_VERSION="$REF"
  if [ "$REF" = "latest" ]; then
    OLD_VERSION="$(gcloud secrets versions describe latest --secret="$SECRET" --project="$PROJECT_ID" --format='value(name.basename())')"
  fi
  case "$OLD_VERSION" in ''|*[!0-9]*) die "Không xác định được phiên bản khóa đang dùng." ;; esac

  ok "Dịch vụ: $URL"
  ok "Khóa đang dùng: secret $SECRET, phiên bản $OLD_VERSION (cấu hình ghi: $REF)"
}

# Hỏi thử bot qua đúng đường khách dùng. /actuator/health vẫn báo UP khi khóa hỏng nên không dùng để kiểm tra.
ask_bot() {
  local id="$1" origin="$2" body try
  for try in 1 2 3; do
    body="$(curl -sS -N -m 90 -X POST "$URL/api/chat/$id" \
      -H "Origin: $origin" -H 'Content-Type: application/json' \
      -d '{"messages":[{"role":"user","content":"Xin chào, bên mình làm dịch vụ gì? Trả lời một câu."}]}' 2>&1)" || true
    if grep -Eq '^event: ?delta' <<<"$body" \
      && grep -Eq '^event: ?done' <<<"$body" \
      && ! grep -Eq '^event: ?error' <<<"$body"; then
      ok "Bot $id trả lời được"
      return 0
    fi
    if [ "$try" -lt 3 ]; then sleep "$RETRY_WAIT"; fi
  done
  info "Bot $id KHÔNG trả lời được. Phản hồi cuối: $(printf '%s' "$body" | tr '\n' ' ' | cut -c1-300)"
  return 1
}

ask_all() {
  local pair failed=0
  for pair in $TENANTS; do
    ask_bot "${pair%%=*}" "${pair#*=}" || failed=1
  done
  return "$failed"
}

# Gọi Claude một câu rất ngắn bằng khóa mới. Khóa đi qua stdin của curl để không lộ trong danh sách tiến trình.
check_new_key() {
  local out code
  out="$(printf 'header = "x-api-key: %s"\n' "$NEW_KEY" | curl -sS -m 60 -K - -w '\n%{http_code}' \
    "$CLAUDE_URL/v1/messages" \
    -H 'anthropic-version: 2023-06-01' -H 'content-type: application/json' \
    -d "{\"model\":\"$MODEL\",\"max_tokens\":16,\"messages\":[{\"role\":\"user\",\"content\":\"ping\"}]}")" \
    || die "Không gọi được Claude để thử khóa. Chưa đổi gì."
  code="${out##*"$NL"}"
  if [ "$code" != "200" ]; then
    info "Claude trả lời: $(printf '%s' "${out%"$NL"*}" | cut -c1-400)"
    die "Khóa mới không dùng được (HTTP $code). Chưa đổi gì, bot vẫn chạy bằng khóa cũ."
  fi
  ok "Khóa mới gọi được $MODEL"
}

use_version() {
  gcloud run services update "$SERVICE" --project="$PROJECT_ID" --region="$REGION" \
    --update-secrets="ANTHROPIC_API_KEY=$SECRET:$1" --quiet
}

roll_back() {
  info "Đang quay lại khóa cũ (phiên bản $OLD_VERSION)..."
  if ! use_version "$OLD_VERSION"; then
    ask_all || info "Bot đang không trả lời khách."
    die "Đổi khóa không thành công và chưa trả được cấu hình về phiên bản $OLD_VERSION. Xem log của $SERVICE ngay, đừng xóa khóa cũ."
  fi
  ask_all || die "Đã trả cấu hình về khóa cũ nhưng bot vẫn không trả lời. Xem log của $SERVICE ngay, đừng xóa khóa cũ."
  die "Đổi khóa không thành công, đã quay lại khóa cũ và bot vẫn trả lời. Đừng xóa khóa cũ."
}

[ -n "$PROJECT_ID" ] || die "Thiếu PROJECT_ID. Ví dụ: PROJECT_ID=ten-project $0 kiem-tra"
command -v gcloud >/dev/null || die "Máy chưa có gcloud."

case "${1:-}" in
  kiem-tra)
    read_config
    ask_all || die "Có bot không trả lời được."
    ;;
  doi)
    read_config
    # Dịch vụ ghim vào một bản cũ thì bản mới không nhận khách, đổi khóa sẽ tưởng xong mà chưa xong.
    [ "$(run_describe --format='value(spec.traffic[0].latestRevision)')" = "True" ] \
      || die "Dịch vụ đang ghim vào một bản cụ thể, không tự chuyển sang bản mới nhất. Chưa đổi gì."
    ask_all || info "Bot đang lỗi sẵn trước khi đổi, vẫn tiếp tục thử khóa mới."

    printf 'Dán khóa Claude mới rồi bấm Enter (chữ không hiện ra): '
    IFS= read -rs NEW_KEY || true
    printf '\n'
    NEW_KEY="$(printf '%s' "$NEW_KEY" | tr -d '[:space:]')"
    case "$NEW_KEY" in
      sk-ant-*[!A-Za-z0-9_-]*) die "Khóa có ký tự lạ. Chưa đổi gì." ;;
      sk-ant-*) ;;
      *) die "Khóa phải bắt đầu bằng sk-ant-. Chưa đổi gì." ;;
    esac
    check_new_key

    # Đang dùng "latest" thì bản nào vừa khởi động cũng lấy ngay khóa mới thêm, trước khi kịp hỏi thử.
    # Ghim về phiên bản cũ trước để khóa mới chỉ có tác dụng ở bước chuyển bên dưới.
    if [ "$REF" = "latest" ]; then
      use_version "$OLD_VERSION" || die "Không ghim được dịch vụ vào phiên bản $OLD_VERSION. Chưa thêm khóa mới."
      ok "Đã ghim tạm vào phiên bản $OLD_VERSION"
    fi

    NEW_VERSION="$(printf '%s' "$NEW_KEY" | gcloud secrets versions add "$SECRET" --project="$PROJECT_ID" \
      --data-file=- --format='value(name.basename())')" || die "Lưu khóa mới vào Secret Manager bị lỗi. Bot vẫn chạy bằng khóa cũ (phiên bản $OLD_VERSION)."
    unset NEW_KEY
    case "$NEW_VERSION" in ''|*[!0-9]*) die "Không đọc được số phiên bản khóa mới. Cấu hình dịch vụ chưa đổi." ;; esac
    ok "Đã lưu khóa mới: phiên bản $NEW_VERSION"

    use_version "$NEW_VERSION" || roll_back
    ok "Dịch vụ đã chuyển sang phiên bản $NEW_VERSION"
    ask_all || roll_back

    printf '\nXong. Việc còn lại:\n'
    info "1. Vào platform.claude.com/keys/api-keys, bấm Disable khóa cũ (bật lại được), chạy lại: $0 kiem-tra"
    info "2. Sau 1 ngày không lỗi thì Delete khóa cũ và tắt phiên bản cũ:"
    info "   gcloud secrets versions disable $OLD_VERSION --secret=$SECRET --project=$PROJECT_ID"
    ;;
  *)
    die "Dùng: PROJECT_ID=<project> $0 kiem-tra | doi"
    ;;
esac
