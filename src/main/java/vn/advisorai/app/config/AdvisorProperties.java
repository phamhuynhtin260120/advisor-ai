package vn.advisorai.app.config;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Cau hinh doc tu application.properties (tien to "advisor."). */
@ConfigurationProperties("advisor")
public record AdvisorProperties(
		Anthropic anthropic,
		Limits limits,
		/** Origin duoc phep goi API voi moi doanh nghiep, dung khi chay thu tren may. */
		List<String> devOrigins,
		/** Cho phep goi API khong co header Origin (curl). Tat (false) khi chay that. */
		boolean allowNoOrigin) {

	public record Anthropic(String apiKey, String model, long maxTokens, String effort) {
	}

	public record Limits(int maxMessages, int maxMessageChars, int perIpPerMinute, int perTenantPerDay) {
	}

	public List<String> devOrigins() {
		return devOrigins == null ? List.of() : devOrigins;
	}
}
