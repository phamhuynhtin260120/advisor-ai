package vn.advisorai.app.chat;

import java.util.List;
import java.util.function.Consumer;

import org.springframework.stereotype.Service;

import com.anthropic.client.AnthropicClient;
import com.anthropic.core.http.StreamResponse;
import com.anthropic.models.messages.CacheControlEphemeral;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.RawMessageStreamEvent;
import com.anthropic.models.messages.TextBlockParam;

import vn.advisorai.app.config.AdvisorProperties;
import vn.advisorai.app.tenant.Tenant;

/** Goi Claude va tra cau tra loi ve dan tung doan chu. */
@Service
public class ChatService {

	private final AnthropicClient client;
	private final AdvisorProperties.Anthropic cfg;

	ChatService(AnthropicClient client, AdvisorProperties props) {
		this.client = client;
		this.cfg = props.anthropic();
	}

	/**
	 * @param onText nhan tung doan chu ngay khi Claude viet ra
	 * @return ly do dung (end_turn, max_tokens, refusal, ...)
	 */
	public String stream(Tenant tenant, List<ChatRequest.Turn> turns, Consumer<String> onText) {
		MessageCreateParams.Builder params = MessageCreateParams.builder()
				.model(cfg.model())
				.maxTokens(cfg.maxTokens())
				.outputConfig(OutputConfig.builder().effort(effort(cfg.effort())).build())
				// Loi dan + kien thuc giong nhau o moi lan hoi, nen cache lai de re va nhanh hon.
				.systemOfTextBlockParams(List.of(TextBlockParam.builder()
						.text(tenant.systemPrompt())
						.cacheControl(CacheControlEphemeral.builder().build())
						.build()));
		for (ChatRequest.Turn t : turns) {
			if ("assistant".equals(t.role())) {
				params.addAssistantMessage(t.content());
			} else {
				params.addUserMessage(t.content());
			}
		}

		String[] stop = { "unknown" };
		try (StreamResponse<RawMessageStreamEvent> response = client.messages().createStreaming(params.build())) {
			response.stream().forEach(event -> {
				event.contentBlockDelta()
						.flatMap(d -> d.delta().text())
						.ifPresent(t -> onText.accept(t.text()));
				event.messageDelta()
						.flatMap(d -> d.delta().stopReason())
						.ifPresent(r -> stop[0] = r.toString());
			});
		}
		return stop[0];
	}

	private static OutputConfig.Effort effort(String value) {
		return switch (value == null ? "" : value.toLowerCase()) {
			case "medium" -> OutputConfig.Effort.MEDIUM;
			case "high" -> OutputConfig.Effort.HIGH;
			default -> OutputConfig.Effort.LOW;
		};
	}
}
