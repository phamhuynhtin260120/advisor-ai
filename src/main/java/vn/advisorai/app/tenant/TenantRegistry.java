package vn.advisorai.app.tenant;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.TreeMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;

/** Doc danh sach doanh nghiep tu classpath:tenants/ mot lan luc khoi dong. */
@Component
public class TenantRegistry {

	private static final Logger log = LoggerFactory.getLogger(TenantRegistry.class);
	private static final PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();

	private final Map<String, Tenant> tenants = new TreeMap<>();

	public TenantRegistry() throws IOException {
		for (Resource props : resolver.getResources("classpath*:tenants/*/tenant.properties")) {
			Tenant tenant = load(props);
			tenants.put(tenant.id(), tenant);
			log.info("Nap doanh nghiep '{}' ({}), loi dan {} ky tu", tenant.id(), tenant.name(),
					tenant.systemPrompt().length());
		}
	}

	public Optional<Tenant> find(String id) {
		return Optional.ofNullable(tenants.get(id));
	}

	public Collection<Tenant> all() {
		return tenants.values();
	}

	private static Tenant load(Resource propsFile) throws IOException {
		Properties p = new Properties();
		try (Reader r = new InputStreamReader(propsFile.getInputStream(), StandardCharsets.UTF_8)) {
			p.load(r);
		}
		String id = required(p, "id");
		String base = "classpath*:tenants/" + id + "/";

		StringBuilder prompt = new StringBuilder(read(base + "persona.md"));
		prompt.append("\n\nKIẾN THỨC\n");
		Resource[] knowledge = resolver.getResources(base + "knowledge/*.md");
		Arrays.sort(knowledge, Comparator.comparing(Resource::getFilename));
		for (Resource k : knowledge) {
			prompt.append("\n# ").append(k.getFilename()).append("\n\n").append(read(k)).append("\n");
		}

		String phone = p.getProperty("phone", "");
		String zalo = p.getProperty("zalo-url", "");
		String text = prompt.toString().replace("{phone}", phone).replace("{zalo}", zalo);

		return new Tenant(id, required(p, "name"), split(p.getProperty("allowed-origins", "")),
				p.getProperty("greeting", "Xin chào, em có thể giúp gì cho anh/chị?"), phone, zalo, text,
				p.getProperty("leads-sheet-id", "").strip(), p.getProperty("leads-code-prefix", id.toUpperCase()).strip());
	}

	private static String read(String pattern) throws IOException {
		Resource[] found = resolver.getResources(pattern);
		if (found.length == 0) {
			throw new IllegalStateException("Thieu file " + pattern);
		}
		return read(found[0]);
	}

	private static String read(Resource r) throws IOException {
		return r.getContentAsString(StandardCharsets.UTF_8).strip();
	}

	private static String required(Properties p, String key) {
		String v = p.getProperty(key);
		if (v == null || v.isBlank()) {
			throw new IllegalStateException("tenant.properties thieu '" + key + "'");
		}
		return v.strip();
	}

	private static List<String> split(String csv) {
		return Arrays.stream(csv.split(",")).map(String::strip).filter(s -> !s.isEmpty()).toList();
	}
}
