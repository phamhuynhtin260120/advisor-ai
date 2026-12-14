package vn.advisorai.app.chat;

import java.util.List;

/** Khung chat gui len toan bo cuoc hoi thoai (server khong luu lich su). */
public record ChatRequest(List<Turn> messages) {

	/** role: "user" (khach) hoac "assistant" (tro ly). */
	public record Turn(String role, String content) {
	}
}
