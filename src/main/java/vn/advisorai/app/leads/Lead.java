package vn.advisorai.app.leads;

/** Phieu yeu cau tro ly ghi lai khi khach muon duoc bao gia hoac lien he. */
public record Lead(
		String customerName,
		String phoneOrZalo,
		String email,
		String service,
		String need,
		String budget,
		String timeline,
		boolean consent,
		String summary) {
}
