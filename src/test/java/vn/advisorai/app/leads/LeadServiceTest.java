package vn.advisorai.app.leads;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import vn.advisorai.app.tenant.Tenant;

class LeadServiceTest {

	static final Tenant TENANT = new Tenant("goldifytech", "GoldifyTech", List.of(), "", "0981 507 338", "",
			"", "sheet-123", "GT");

	static class FakeSink implements LeadSink {
		final List<List<String>> rows = new ArrayList<>();
		boolean fail;

		@Override
		public void append(String sheetId, List<String> row) throws IOException {
			if (fail) {
				throw new IOException("loi gia");
			}
			assertThat(sheetId).isEqualTo("sheet-123");
			rows.add(row);
		}
	}

	static Map<String, Object> input() {
		Map<String, Object> m = new HashMap<>();
		m.put("ten_khach", "Anh Nam");
		m.put("so_dien_thoai_zalo", "0901 234 567");
		m.put("dich_vu", "website");
		m.put("mo_ta_nhu_cau", "Web bán quần áo, nhận đơn online");
		m.put("dong_y_lien_he", true);
		m.put("tom_tat_hoi_thoai", "Khách bán quần áo, inbox quá tải, muốn web đặt hàng.");
		return m;
	}

	@Test
	void savesValidLead() {
		FakeSink sink = new FakeSink();
		var r = new LeadService(sink).save(TENANT, input(), "1.1.1.1");
		assertThat(r.ok()).isTrue();
		assertThat(sink.rows).hasSize(1);
		List<String> row = sink.rows.getFirst();
		assertThat(row).hasSize(13);
		assertThat(row.get(1)).matches("GT-\\d{6}-[A-Z2-9]{4}");
		assertThat(row.get(2)).isEqualTo("GoldifyTech");
		assertThat(row.get(4)).isEqualTo("0901 234 567");
		assertThat(row.get(10)).isEqualTo("Có");
		assertThat(row.get(12)).isEqualTo("Mới");
		assertThat(r.message()).contains(row.get(1));
	}

	@Test
	void refusesWithoutConsent() {
		FakeSink sink = new FakeSink();
		Map<String, Object> in = input();
		in.put("dong_y_lien_he", false);
		var r = new LeadService(sink).save(TENANT, in, "1.1.1.1");
		assertThat(r.ok()).isFalse();
		assertThat(sink.rows).isEmpty();
	}

	@Test
	void refusesWithoutContact() {
		FakeSink sink = new FakeSink();
		Map<String, Object> in = input();
		in.put("so_dien_thoai_zalo", "chưa có");
		var r = new LeadService(sink).save(TENANT, in, "1.1.1.1");
		assertThat(r.ok()).isFalse();
		assertThat(sink.rows).isEmpty();
	}

	@Test
	void acceptsEmailOnly() {
		FakeSink sink = new FakeSink();
		Map<String, Object> in = input();
		in.remove("so_dien_thoai_zalo");
		in.put("email", "nam@example.com");
		assertThat(new LeadService(sink).save(TENANT, in, "1.1.1.1").ok()).isTrue();
	}

	@Test
	void limitsLeadsPerIp() {
		FakeSink sink = new FakeSink();
		LeadService service = new LeadService(sink);
		for (int i = 0; i < 3; i++) {
			assertThat(service.save(TENANT, input(), "2.2.2.2").ok()).isTrue();
		}
		assertThat(service.save(TENANT, input(), "2.2.2.2").ok()).isFalse();
		assertThat(service.save(TENANT, input(), "3.3.3.3").ok()).isTrue();
		assertThat(sink.rows).hasSize(4);
	}

	@Test
	void sinkErrorPointsCustomerToZalo() {
		FakeSink sink = new FakeSink();
		sink.fail = true;
		var r = new LeadService(sink).save(TENANT, input(), "1.1.1.1");
		assertThat(r.ok()).isFalse();
		assertThat(r.message()).contains("0981 507 338").doesNotContain("loi gia");
	}
}
