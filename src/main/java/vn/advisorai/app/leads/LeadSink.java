package vn.advisorai.app.leads;

import java.io.IOException;
import java.util.List;

/** Noi ghi phieu yeu cau (Google Sheet khi chay that, ban gia khi test). */
public interface LeadSink {

	/** Ghi them mot dong vao cuoi bang. */
	void append(String sheetId, List<String> row) throws IOException;
}
