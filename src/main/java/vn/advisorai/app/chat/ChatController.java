package vn.advisorai.app.chat;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import jakarta.servlet.http.HttpServletRequest;
import vn.advisorai.app.config.AdvisorProperties;
import vn.advisorai.app.tenant.Tenant;
import vn.advisorai.app.tenant.TenantRegistry;

/**
 * API cho khung chat tren website.
 *
 * GET  /api/tenants/{id}  thong tin hien thi (ten, loi chao, Zalo, so dien thoai)
 * POST /api/chat/{id}     gui cuoc hoi thoai, nhan cau tra loi dang Server-Sent Events:
 *                         event "delta" {t: doan chu}, roi "done" {handoff} hoac "error" {message}
 */
@RestController
public class ChatController {

	private static final Logger log = LoggerFactory.getLogger(ChatController.class);

	private final TenantRegistry tenants;
	private final ChatService chat;
	private final AdvisorProperties props;
	private final RateLimiter perIp;
	private final RateLimiter perTenant;
	private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

	ChatController(TenantRegistry tenants, ChatService chat, AdvisorProperties props) {
		this.tenants = tenants;
		this.chat = chat;
		this.props = props;
		this.perIp = new RateLimiter(props.limits().perIpPerMinute(), Duration.ofMinutes(1));
		this.perTenant = new RateLimiter(props.limits().perTenantPerDay(), Duration.ofDays(1));
	}

	public record TenantInfo(String id, String name, String greeting, String phone, String zaloUrl) {
	}

	@GetMapping("/api/tenants/{id}")
	TenantInfo info(@PathVariable String id) {
		Tenant t = tenant(id);
		return new TenantInfo(t.id(), t.name(), t.greeting(), t.phone(), t.zaloUrl());
	}

	@PostMapping(path = "/api/chat/{id}", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	SseEmitter chat(@PathVariable String id, @RequestBody ChatRequest request, HttpServletRequest http) {
		Tenant tenant = tenant(id);
		checkOrigin(tenant, http.getHeader("Origin"));
		List<ChatRequest.Turn> turns = clean(request);

		if (!perIp.tryAcquire(tenant.id() + "|" + clientIp(http))) {
			throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Gui qua nhanh, thu lai sau 1 phut");
		}
		if (!perTenant.tryAcquire(tenant.id())) {
			throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Het luot trong ngay");
		}

		String ip = clientIp(http);
		SseEmitter emitter = new SseEmitter(Duration.ofSeconds(120).toMillis());
		executor.submit(() -> {
			long started = System.currentTimeMillis();
			try {
				String stop = chat.stream(tenant, turns, ip, text -> send(emitter, "delta", Map.of("t", text)));
				// Neu Claude tu choi hoac bi cat ngang, khung chat moi khach nhan Zalo / goi dien.
				boolean handoff = !"end_turn".equalsIgnoreCase(stop);
				send(emitter, "done", Map.of("handoff", handoff));
				emitter.complete();
				log.info("chat tenant={} turns={} stop={} ms={}", tenant.id(), turns.size(), stop,
						System.currentTimeMillis() - started);
			} catch (Exception e) {
				// Khong ghi noi dung tin nhan cua khach vao log.
				log.warn("chat tenant={} loi: {}", tenant.id(), e.toString());
				try {
					send(emitter, "error", Map.of("message", fallback(tenant)));
					emitter.complete();
				} catch (RuntimeException ignored) {
					emitter.completeWithError(e);
				}
			}
		});
		return emitter;
	}

	private Tenant tenant(String id) {
		return tenants.find(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
	}

	private void checkOrigin(Tenant tenant, String origin) {
		if (origin == null) {
			if (!props.allowNoOrigin()) {
				throw new ResponseStatusException(HttpStatus.FORBIDDEN);
			}
			return;
		}
		if (!tenant.allowedOrigins().contains(origin) && !props.devOrigins().contains(origin)) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN);
		}
	}

	/** Kiem tra va cat ngan cuoc hoi thoai de khach khong gui qua dai (ton tien). */
	private List<ChatRequest.Turn> clean(ChatRequest request) {
		if (request == null || request.messages() == null || request.messages().isEmpty()) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Thieu tin nhan");
		}
		int max = props.limits().maxMessageChars();
		List<ChatRequest.Turn> turns = new ArrayList<>();
		for (ChatRequest.Turn t : request.messages()) {
			if (t == null || t.content() == null || t.content().isBlank()) {
				continue;
			}
			String role = "assistant".equals(t.role()) ? "assistant" : "user";
			String content = t.content().strip();
			if (content.length() > max) {
				content = content.substring(0, max);
			}
			turns.add(new ChatRequest.Turn(role, content));
		}
		int keep = props.limits().maxMessages();
		if (turns.size() > keep) {
			turns = new ArrayList<>(turns.subList(turns.size() - keep, turns.size()));
		}
		while (!turns.isEmpty() && !"user".equals(turns.getFirst().role())) {
			turns.removeFirst();
		}
		if (turns.isEmpty() || !"user".equals(turns.getLast().role())) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tin cuoi phai la cua khach");
		}
		return turns;
	}

	private static String clientIp(HttpServletRequest http) {
		String forwarded = http.getHeader("X-Forwarded-For");
		if (forwarded != null && !forwarded.isBlank()) {
			// Cloud Run them IP that cua khach vao CUOI; cac muc dau do khach tu gui, co the gia mao.
			String[] parts = forwarded.split(",");
			return parts[parts.length - 1].strip();
		}
		return http.getRemoteAddr();
	}

	private static String fallback(Tenant t) {
		return "Dạ hiện em đang bận chút, anh/chị nhắn Zalo hoặc gọi " + t.phone()
				+ " để bên em hỗ trợ ngay nhé.";
	}

	private static void send(SseEmitter emitter, String name, Object data) {
		try {
			emitter.send(SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON));
		} catch (IOException e) {
			throw new IllegalStateException("Khach da dong ket noi", e);
		}
	}
}
