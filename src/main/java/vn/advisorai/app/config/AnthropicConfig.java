package vn.advisorai.app.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;

@Configuration
public class AnthropicConfig {

	/**
	 * Client goi Claude. Key lay tu bien moi truong ANTHROPIC_API_KEY (tren Cloud Run duoc gan tu
	 * Secret Manager "anthropic-api-key"). Khong bao gio ghi key vao code hay file cau hinh.
	 */
	@Bean(destroyMethod = "close")
	AnthropicClient anthropicClient(AdvisorProperties props) {
		String key = props.anthropic().apiKey();
		if (key == null || key.isBlank()) {
			return AnthropicOkHttpClient.fromEnv();
		}
		return AnthropicOkHttpClient.builder().apiKey(key).build();
	}
}
