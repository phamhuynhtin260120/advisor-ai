package vn.advisorai.app.tenant;

import java.util.List;

/**
 * Mot doanh nghiep dung tro ly. Moi doanh nghiep co thu muc rieng trong
 * src/main/resources/tenants/&lt;id&gt;/: tenant.properties, persona.md va knowledge/*.md.
 *
 * leadsSheetId: Google Sheet luu phieu yeu cau tu chat (rong = khong bat chuc nang luu phieu).
 * leadsCodePrefix: tien to ma phieu, vi du "GT" cho GT-261221-A7KQ.
 */
public record Tenant(
		String id,
		String name,
		List<String> allowedOrigins,
		String greeting,
		String phone,
		String zaloUrl,
		String systemPrompt,
		String leadsSheetId,
		String leadsCodePrefix) {

	public boolean leadsEnabled() {
		return leadsSheetId != null && !leadsSheetId.isBlank();
	}
}
