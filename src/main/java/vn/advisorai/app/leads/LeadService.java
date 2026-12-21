package vn.advisorai.app.leads;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import vn.advisorai.app.chat.RateLimiter;
import vn.advisorai.app.tenant.Tenant;

/**
 * Kiem tra va luu phieu yeu cau. Ket qua tra ve la loi nhan cho Claude (tool_result), khong phai
 * cho khach: Claude se tu dien dat lai cho khach.
 */
@Service
public class LeadService {

	private static final Logger log = LoggerFactory.getLogger(LeadService.class);
	private static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");
	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
	private static final DateTimeFormatter CODE_DATE = DateTimeFormatter.ofPattern("yyMMdd");
	private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
	private static final SecureRandom random = new SecureRandom();

	/** Ket qua cho Claude: ok=false thi gui tool_result kem is_error. */
	public record Result(boolean ok, String message) {
	}

	private final LeadSink sink;
	// Chong spam: moi dia chi IP toi da 3 phieu moi gio cho moi doanh nghiep.
	private final RateLimiter perIp = new RateLimiter(3, Duration.ofHours(1));

	LeadService(LeadSink sink) {
		this.sink = sink;
	}

	public Result save(Tenant tenant, Map<String, Object> input, String clientIp) {
		Lead lead = parse(input);
		String problem = validate(lead);
		if (problem != null) {
			return new Result(false, problem);
		}
		if (!perIp.tryAcquire(tenant.id() + "|" + clientIp)) {
			return new Result(false, "Đã lưu đủ số phiếu cho cuộc trò chuyện này. Không lưu thêm; mời khách nhắn Zalo "
					+ tenant.phone() + " nếu cần bổ sung thông tin.");
		}
		ZonedDateTime now = ZonedDateTime.now(VIETNAM);
		String code = tenant.leadsCodePrefix() + "-" + CODE_DATE.format(now) + "-" + randomCode(4);
		List<String> row = List.of(
				TIME.format(now), code, tenant.name(), lead.customerName(), lead.phoneOrZalo(), lead.email(),
				lead.service(), lead.need(), lead.budget(), lead.timeline(), lead.consent() ? "Có" : "Không",
				lead.summary(), "Mới");
		try {
			sink.append(tenant.leadsSheetId(), row);
			// Khong ghi thong tin khach vao log, chi ghi ma phieu.
			log.info("luu phieu tenant={} ma={}", tenant.id(), code);
			return new Result(true, "Đã lưu phiếu, mã " + code + ". Báo khách mã phiếu và cho biết người phụ trách "
					+ "của " + tenant.name() + " sẽ liên hệ qua thông tin khách đã cho. Không hứa thời gian cụ thể.");
		} catch (Exception e) {
			log.warn("luu phieu tenant={} loi: {}", tenant.id(), e.toString());
			return new Result(false, "Không lưu được phiếu do lỗi hệ thống. Xin lỗi khách ngắn gọn (không nói chi tiết "
					+ "lỗi) và mời khách nhắn Zalo hoặc gọi " + tenant.phone() + " để được hỗ trợ ngay.");
		}
	}

	static Lead parse(Map<String, Object> in) {
		return new Lead(
				text(in, "ten_khach", 100), text(in, "so_dien_thoai_zalo", 40), text(in, "email", 120),
				text(in, "dich_vu", 100), text(in, "mo_ta_nhu_cau", 1500), text(in, "ngan_sach", 200),
				text(in, "thoi_gian_mong_muon", 200), Boolean.TRUE.equals(in.get("dong_y_lien_he")),
				text(in, "tom_tat_hoi_thoai", 2000));
	}

	static String validate(Lead lead) {
		if (!lead.consent()) {
			return "Chưa lưu: khách chưa đồng ý cho dùng thông tin liên lạc để liên hệ. Hỏi khách đồng ý trước.";
		}
		boolean phoneOk = !lead.phoneOrZalo().isEmpty() && lead.phoneOrZalo().replaceAll("\\D", "").length() >= 9
				&& lead.phoneOrZalo().replaceAll("\\D", "").length() <= 12;
		boolean emailOk = lead.email().matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");
		if (!phoneOk && !emailOk) {
			return "Chưa lưu: thiếu số điện thoại/Zalo hoặc email hợp lệ. Hỏi lại khách một cách liên lạc.";
		}
		if (lead.need().isEmpty()) {
			return "Chưa lưu: thiếu mô tả nhu cầu. Tóm tắt nhu cầu khách đã nói rồi gọi lại.";
		}
		return null;
	}

	private static String text(Map<String, Object> in, String key, int max) {
		Object v = in.get(key);
		if (v == null) {
			return "";
		}
		String s = v.toString().replaceAll("[\\p{Cntrl}&&[^\\n]]", " ").strip();
		return s.length() > max ? s.substring(0, max) : s;
	}

	private static String randomCode(int n) {
		StringBuilder sb = new StringBuilder(n);
		for (int i = 0; i < n; i++) {
			sb.append(CODE_CHARS.charAt(random.nextInt(CODE_CHARS.length())));
		}
		return sb.toString();
	}
}
