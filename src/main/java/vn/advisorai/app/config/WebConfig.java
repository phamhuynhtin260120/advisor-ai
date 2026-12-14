package vn.advisorai.app.config;

import java.util.LinkedHashSet;
import java.util.Set;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import vn.advisorai.app.tenant.Tenant;
import vn.advisorai.app.tenant.TenantRegistry;

/** Cho phep trinh duyet tren website cua tung doanh nghiep goi /api/**. */
@Configuration
public class WebConfig implements WebMvcConfigurer {

	private final TenantRegistry tenants;
	private final AdvisorProperties props;

	WebConfig(TenantRegistry tenants, AdvisorProperties props) {
		this.tenants = tenants;
		this.props = props;
	}

	@Override
	public void addCorsMappings(CorsRegistry registry) {
		Set<String> origins = new LinkedHashSet<>(props.devOrigins());
		for (Tenant t : tenants.all()) {
			origins.addAll(t.allowedOrigins());
		}
		registry.addMapping("/api/**")
				.allowedOrigins(origins.toArray(String[]::new))
				.allowedMethods("GET", "POST", "OPTIONS")
				.allowedHeaders("Content-Type")
				.maxAge(3600);
	}
}
