package vn.advisorai.app.tenant;

import java.util.List;

/**
 * Mot doanh nghiep dung tro ly. Moi doanh nghiep co thu muc rieng trong
 * src/main/resources/tenants/&lt;id&gt;/: tenant.properties, persona.md va knowledge/*.md.
 */
public record Tenant(
		String id,
		String name,
		List<String> allowedOrigins,
		String greeting,
		String phone,
		String zaloUrl,
		String systemPrompt) {
}
