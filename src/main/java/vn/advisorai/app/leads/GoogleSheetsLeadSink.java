package vn.advisorai.app.leads;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

/**
 * Ghi phieu vao Google Sheet bang Sheets API (values.append).
 *
 * Tren Cloud Run, token lay tu metadata server cua service account dang chay service, nen khong
 * can file key nao. Chay tren may thi dat bien ADVISOR_SHEETS_TOKEN (token co quyen spreadsheets).
 */
@Component
class GoogleSheetsLeadSink implements LeadSink {

	private static final String SCOPE = "https://www.googleapis.com/auth/spreadsheets";
	private static final String METADATA_TOKEN = "http://metadata.google.internal/computeMetadata/v1/instance/"
			+ "service-accounts/default/token?scopes=" + URLEncoder.encode(SCOPE, StandardCharsets.UTF_8);

	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
	private final JsonMapper json = JsonMapper.builder().build();

	private String token;
	private Instant tokenExpires = Instant.EPOCH;

	@Override
	public void append(String sheetId, List<String> row) throws IOException {
		// RAW: luu nguyen van, khong bien chu khach go thanh cong thuc.
		String url = "https://sheets.googleapis.com/v4/spreadsheets/" + URLEncoder.encode(sheetId, StandardCharsets.UTF_8)
				+ "/values/A1:append?valueInputOption=RAW&insertDataOption=INSERT_ROWS";
		String body = json.writeValueAsString(Map.of("values", List.of(row)));
		HttpRequest req = HttpRequest.newBuilder(URI.create(url))
				.timeout(Duration.ofSeconds(10))
				.header("Authorization", "Bearer " + token())
				.header("Content-Type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(body))
				.build();
		HttpResponse<String> res = send(req);
		if (res.statusCode() / 100 != 2) {
			throw new IOException("Sheets API tra ve " + res.statusCode());
		}
	}

	private synchronized String token() throws IOException {
		String local = System.getenv("ADVISOR_SHEETS_TOKEN");
		if (local != null && !local.isBlank()) {
			return local.strip();
		}
		if (token != null && Instant.now().isBefore(tokenExpires)) {
			return token;
		}
		HttpRequest req = HttpRequest.newBuilder(URI.create(METADATA_TOKEN))
				.timeout(Duration.ofSeconds(5))
				.header("Metadata-Flavor", "Google")
				.build();
		HttpResponse<String> res = send(req);
		if (res.statusCode() != 200) {
			throw new IOException("Khong lay duoc token tu metadata server: " + res.statusCode());
		}
		var node = json.readTree(res.body());
		token = node.get("access_token").asString();
		tokenExpires = Instant.now().plusSeconds(node.get("expires_in").asLong() - 60);
		return token;
	}

	private HttpResponse<String> send(HttpRequest req) throws IOException {
		try {
			return http.send(req, HttpResponse.BodyHandlers.ofString());
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IOException("Bi ngat khi goi " + req.uri().getHost(), e);
		}
	}
}
