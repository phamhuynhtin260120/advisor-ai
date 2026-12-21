package vn.advisorai.app.chat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import org.springframework.stereotype.Service;

import com.anthropic.client.AnthropicClient;
import com.anthropic.core.JsonValue;
import com.anthropic.core.http.StreamResponse;
import com.anthropic.helpers.MessageAccumulator;
import com.anthropic.models.messages.CacheControlEphemeral;
import com.anthropic.models.messages.ContentBlockParam;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageContentParam;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.RawMessageStreamEvent;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.TextBlockParam;
import com.anthropic.models.messages.Tool;
import com.anthropic.models.messages.ToolResultBlockParam;
import com.anthropic.models.messages.ToolUseBlock;

import vn.advisorai.app.config.AdvisorProperties;
import vn.advisorai.app.leads.LeadService;
import vn.advisorai.app.tenant.Tenant;

/**
 * Goi Claude va tra cau tra loi ve dan tung doan chu.
 *
 * Voi doanh nghiep co bat luu phieu (leads-sheet-id), Claude duoc dung cong cu luu_phieu_yeu_cau:
 * khi Claude goi cong cu, server ghi phieu roi goi Claude them mot lan de Claude bao lai cho khach.
 */
@Service
public class ChatService {

	static final String LEAD_TOOL = "luu_phieu_yeu_cau";
	// Toi da so lan goi cong cu trong mot luot tra loi, tranh vong lap ton tien.
	private static final int MAX_TOOL_ROUNDS = 1;

	private final AnthropicClient client;
	private final AdvisorProperties.Anthropic cfg;
	private final LeadService leads;

	ChatService(AnthropicClient client, AdvisorProperties props, LeadService leads) {
		this.client = client;
		this.cfg = props.anthropic();
		this.leads = leads;
	}

	/**
	 * @param onText nhan tung doan chu ngay khi Claude viet ra
	 * @return ly do dung (end_turn, max_tokens, refusal, ...)
	 */
	public String stream(Tenant tenant, List<ChatRequest.Turn> turns, String clientIp, Consumer<String> onText) {
		MessageCreateParams.Builder params = MessageCreateParams.builder()
				.model(cfg.model())
				.maxTokens(cfg.maxTokens())
				.outputConfig(OutputConfig.builder().effort(effort(cfg.effort())).build())
				// Loi dan + kien thuc giong nhau o moi lan hoi, nen cache lai de re va nhanh hon.
				.systemOfTextBlockParams(List.of(TextBlockParam.builder()
						.text(tenant.systemPrompt())
						.cacheControl(CacheControlEphemeral.builder().build())
						.build()));
		if (tenant.leadsEnabled()) {
			params.addTool(leadTool());
		}
		for (ChatRequest.Turn t : turns) {
			if ("assistant".equals(t.role())) {
				params.addAssistantMessage(t.content());
			} else {
				params.addUserMessage(t.content());
			}
		}

		for (int round = 0;; round++) {
			Message message = streamOnce(params.build(), onText);
			String stop = message.stopReason().map(StopReason::toString).orElse("unknown");
			List<ToolUseBlock> calls = message.content().stream()
					.flatMap(b -> b.toolUse().stream())
					.toList();
			if (!message.stopReason().map(StopReason.TOOL_USE::equals).orElse(false) || calls.isEmpty()
					|| round >= MAX_TOOL_ROUNDS) {
				return stop;
			}
			params.addMessage(message);
			List<ContentBlockParam> results = new ArrayList<>();
			for (ToolUseBlock call : calls) {
				LeadService.Result r = LEAD_TOOL.equals(call.name())
						? leads.save(tenant, input(call), clientIp)
						: new LeadService.Result(false, "Không có công cụ " + call.name());
				results.add(ContentBlockParam.ofToolResult(ToolResultBlockParam.builder()
						.toolUseId(call.id())
						.content(r.message())
						.isError(!r.ok())
						.build()));
			}
			params.addUserMessage(MessageContentParam.ofContentBlockParams(results));
		}
	}

	private Message streamOnce(MessageCreateParams params, Consumer<String> onText) {
		MessageAccumulator acc = MessageAccumulator.create();
		try (StreamResponse<RawMessageStreamEvent> response = client.messages().createStreaming(params)) {
			response.stream().forEach(event -> {
				acc.accumulate(event);
				event.contentBlockDelta()
						.flatMap(d -> d.delta().text())
						.ifPresent(t -> onText.accept(t.text()));
			});
		}
		return acc.message();
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> input(ToolUseBlock call) {
		try {
			Map<String, Object> m = call._input().convert(Map.class);
			return m == null ? Map.of() : m;
		} catch (RuntimeException e) {
			return Map.of();
		}
	}

	static Tool leadTool() {
		Map<String, Object> props = new LinkedHashMap<>();
		props.put("ten_khach", str("Tên hoặc cách xưng hô khách tự nêu. Để trống nếu khách không nói."));
		props.put("so_dien_thoai_zalo", str("Số điện thoại hoặc Zalo khách cung cấp, đúng như khách đã xác nhận."));
		props.put("email", str("Email khách cung cấp, nếu có."));
		props.put("dich_vu", str("Loại dịch vụ: website, phần mềm quản lý, ứng dụng di động, Zalo Mini App, game, khác."));
		props.put("mo_ta_nhu_cau", str("Tóm tắt nhu cầu của khách bằng lời rõ ràng: đang làm gì, vướng gì, muốn gì."));
		props.put("ngan_sach", str("Ngân sách khách tự nêu, nguyên văn. Để trống nếu khách không nói. Không tự đoán."));
		props.put("thoi_gian_mong_muon", str("Thời điểm khách muốn có sản phẩm, nếu khách nói."));
		props.put("dong_y_lien_he", Map.of("type", "boolean",
				"description", "true chỉ khi khách đã đồng ý rõ ràng cho công ty dùng thông tin này để liên hệ tư vấn."));
		props.put("tom_tat_hoi_thoai", str("Tóm tắt cuộc trò chuyện trong 2-4 câu, cho người phụ trách đọc trước khi gọi."));
		Tool.InputSchema.Properties.Builder pb = Tool.InputSchema.Properties.builder();
		props.forEach((k, v) -> pb.putAdditionalProperty(k, JsonValue.from(v)));
		return Tool.builder()
				.name(LEAD_TOOL)
				.description("Lưu phiếu yêu cầu để người phụ trách liên hệ khách báo giá/tư vấn. Chỉ gọi khi: khách muốn "
						+ "được báo giá hoặc liên hệ; đã có ít nhất số điện thoại/Zalo hoặc email; đã đọc lại thông tin và "
						+ "khách xác nhận đúng; khách đồng ý cho dùng thông tin để liên hệ. Mỗi cuộc trò chuyện chỉ gọi một "
						+ "lần, trừ khi khách sửa thông tin. Không gọi nếu trong cuộc trò chuyện đã báo mã phiếu.")
				.inputSchema(Tool.InputSchema.builder()
						.properties(pb.build())
						.required(List.of("so_dien_thoai_zalo", "dich_vu", "mo_ta_nhu_cau", "dong_y_lien_he",
								"tom_tat_hoi_thoai"))
						.build())
				.build();
	}

	private static Map<String, Object> str(String description) {
		return Map.of("type", "string", "description", description);
	}

	private static OutputConfig.Effort effort(String value) {
		return switch (value == null ? "" : value.toLowerCase()) {
			case "medium" -> OutputConfig.Effort.MEDIUM;
			case "high" -> OutputConfig.Effort.HIGH;
			default -> OutputConfig.Effort.LOW;
		};
	}
}
