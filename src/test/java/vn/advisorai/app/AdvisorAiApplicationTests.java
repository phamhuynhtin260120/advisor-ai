package vn.advisorai.app;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import vn.advisorai.app.tenant.TenantRegistry;

// Chay khong can key that: client Anthropic chi duoc tao, khong goi API.
@SpringBootTest(properties = "advisor.anthropic.api-key=test-key")
class AdvisorAiApplicationTests {

	@Autowired
	TenantRegistry tenants;

	@Test
	void loadsDdxTenant() {
		var ddx = tenants.find("ddx").orElseThrow();
		assertThat(ddx.name()).isEqualTo("DDX Express");
		assertThat(ddx.systemPrompt()).contains("KIẾN THỨC").contains("0931 345 456");
		assertThat(ddx.allowedOrigins()).contains("https://ddxpress.vn");
	}

	@Test
	void loadsGoldifyTechTenant() {
		var g = tenants.find("goldifytech").orElseThrow();
		assertThat(g.name()).isEqualTo("GoldifyTech");
		assertThat(g.systemPrompt()).contains("KIẾN THỨC").contains("0981 507 338").doesNotContain("{phone}");
		assertThat(g.allowedOrigins()).contains("https://goldifytech.vn");
		assertThat(g.leadsEnabled()).isTrue();
		assertThat(g.leadsCodePrefix()).isEqualTo("GT");
		assertThat(g.systemPrompt()).contains("luu_phieu_yeu_cau");
	}

	@Test
	void ddxHasNoLeadSheet() {
		assertThat(tenants.find("ddx").orElseThrow().leadsEnabled()).isFalse();
	}

}
