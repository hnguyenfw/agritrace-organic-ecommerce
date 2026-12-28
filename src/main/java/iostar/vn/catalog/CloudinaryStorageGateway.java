package iostar.vn.catalog;

import iostar.vn.common.BusinessException;
import iostar.vn.config.HybridProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

@Component
@ConditionalOnProperty(prefix = "agritrace.storage", name = "mode", havingValue = "cloudinary")
public class CloudinaryStorageGateway implements StorageGateway {

	private final HybridProperties hybridProperties;
	private final RestClient restClient;
	private final ObjectMapper objectMapper;
	private final Clock clock;

	@Autowired
	public CloudinaryStorageGateway(
			HybridProperties hybridProperties,
			ObjectMapper objectMapper,
			Clock clock
	) {
		this(hybridProperties, RestClient.builder().build(), objectMapper, clock);
	}

	CloudinaryStorageGateway(
			HybridProperties hybridProperties,
			RestClient restClient,
			ObjectMapper objectMapper,
			Clock clock
	) {
		this.hybridProperties = hybridProperties;
		this.restClient = restClient;
		this.objectMapper = objectMapper;
		this.clock = clock;
	}

	@Override
	public String upload(MultipartFile file, String folder) {
		return uploadInternal(file, folder, false).url();
	}

	@Override
	public StoredAsset uploadWithMeta(MultipartFile file, String folder) {
		return uploadInternal(file, folder, true);
	}

	private StoredAsset uploadInternal(MultipartFile file, String folder, boolean requirePublicId) {
		LocalStorageGateway.ValidatedUpload validated = LocalStorageGateway.validate(file, folder);

		HybridProperties.Storage cfg = hybridProperties.getStorage();
		if (isBlank(cfg.getCloudinaryCloudName())
				|| isBlank(cfg.getCloudinaryApiKey())
				|| isBlank(cfg.getCloudinaryApiSecret())) {
			throw new BusinessException("STORAGE_MISCONFIGURED", HttpStatus.INTERNAL_SERVER_ERROR,
					"Thiếu cấu hình Cloudinary");
		}

		String cloudName = cfg.getCloudinaryCloudName().trim();
		String apiKey = cfg.getCloudinaryApiKey().trim();
		String apiSecret = cfg.getCloudinaryApiSecret().trim();
		String timestamp = String.valueOf(Instant.now(clock).getEpochSecond());
		String fullFolder = "agritrace/" + validated.folder();
		String signature = sha1Hex("folder=" + fullFolder + "&timestamp=" + timestamp + apiSecret);

		String uploadFilename = UUID.randomUUID() + "." + validated.extension();
		ByteArrayResource fileResource = new ByteArrayResource(validated.bytes()) {
			@Override
			public String getFilename() {
				return uploadFilename;
			}
		};

		MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
		body.add("file", fileResource);
		body.add("api_key", apiKey);
		body.add("timestamp", timestamp);
		body.add("folder", fullFolder);
		body.add("signature", signature);

		String endpoint = "https://api.cloudinary.com/v1_1/" + cloudName + "/image/upload";
		try {
			String responseBody = restClient.post()
					.uri(endpoint)
					.contentType(MediaType.MULTIPART_FORM_DATA)
					.body(body)
					.retrieve()
					.body(String.class);

			if (isBlank(responseBody)) {
				throw new BusinessException("CLOUDINARY_ERROR", HttpStatus.BAD_GATEWAY,
						"Cloudinary trả về phản hồi rỗng");
			}
			JsonNode root = objectMapper.readTree(responseBody);
			String secureUrl = root.path("secure_url").asString("");
			if (isBlank(secureUrl)) {
				secureUrl = root.path("url").asString("");
			}
			if (isBlank(secureUrl)) {
				throw new BusinessException("CLOUDINARY_ERROR", HttpStatus.BAD_GATEWAY,
						"Không nhận được URL hình ảnh từ Cloudinary");
			}
			String publicId = root.path("public_id").asString("");
			if (requirePublicId && isBlank(publicId)) {
				throw new BusinessException("CLOUDINARY_ERROR", HttpStatus.BAD_GATEWAY,
						"Không nhận được public_id hình ảnh từ Cloudinary");
			}
			return new StoredAsset(secureUrl, publicId);
		} catch (RestClientException ex) {
			throw new BusinessException("CLOUDINARY_ERROR", HttpStatus.BAD_GATEWAY,
					"Không thể tải ảnh lên Cloudinary");
		}
	}

	private static String sha1Hex(String value) {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-1");
			byte[] hashed = digest.digest(value.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(hashed);
		} catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("SHA-1 algorithm unavailable", ex);
		}
	}

	private static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}
}
