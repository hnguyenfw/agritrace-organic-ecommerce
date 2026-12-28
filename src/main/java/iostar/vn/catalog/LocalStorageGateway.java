package iostar.vn.catalog;

import iostar.vn.common.BusinessException;
import iostar.vn.config.HybridProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

@Component
@ConditionalOnProperty(prefix = "agritrace.storage", name = "mode", havingValue = "local", matchIfMissing = true)
@RequiredArgsConstructor
public class LocalStorageGateway implements StorageGateway {

	static final long MAX_FILE_SIZE_BYTES = 5_242_880L;
	private static final Set<String> ALLOWED_EXTENSIONS = Set.of("jpg", "jpeg", "png", "webp");
	private static final Pattern SAFE_FOLDER_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]{1,64}$");

	private final HybridProperties hybridProperties;

	@Override
	public String upload(MultipartFile file, String folder) {
		return uploadWithMeta(file, folder).url();
	}

	@Override
	public StoredAsset uploadWithMeta(MultipartFile file, String folder) {
		ValidatedUpload validated = validate(file, folder);

		Path rootDir = Path.of(hybridProperties.getStorage().getLocalDir())
				.toAbsolutePath()
				.normalize();
		Path folderDir = rootDir.resolve(validated.folder()).normalize();
		if (!folderDir.startsWith(rootDir)) {
			throw new BusinessException("INVALID_PATH", HttpStatus.BAD_REQUEST, "Đường dẫn lưu trữ không hợp lệ");
		}

		String filename = UUID.randomUUID() + "." + validated.extension();
		Path target = folderDir.resolve(filename).normalize();
		if (!target.startsWith(folderDir) || !target.startsWith(rootDir)) {
			throw new BusinessException("INVALID_PATH", HttpStatus.BAD_REQUEST, "Đường dẫn tệp không hợp lệ");
		}

		try {
			Files.createDirectories(folderDir);
			Files.write(target, validated.bytes());
		} catch (IOException ex) {
			throw new BusinessException("STORAGE_ERROR", HttpStatus.INTERNAL_SERVER_ERROR, "Không thể lưu tệp hình ảnh");
		}

		String relativeKey = validated.folder() + "/" + filename;
		return new StoredAsset("/uploads/" + relativeKey, relativeKey);
	}

	static ValidatedUpload validate(MultipartFile file, String folder) {
		if (folder == null || !SAFE_FOLDER_PATTERN.matcher(folder.trim()).matches()) {
			throw new BusinessException("INVALID_FOLDER", HttpStatus.BAD_REQUEST, "Thư mục lưu trữ không hợp lệ");
		}
		String safeFolder = folder.trim();

		if (file == null || file.isEmpty()) {
			throw new BusinessException("EMPTY_FILE", HttpStatus.BAD_REQUEST, "Tệp hình ảnh không được để trống");
		}
		if (file.getSize() > MAX_FILE_SIZE_BYTES) {
			throw new BusinessException("FILE_TOO_LARGE", HttpStatus.BAD_REQUEST, "Dung lượng ảnh vượt quá giới hạn 5MB");
		}

		String originalFilename = file.getOriginalFilename();
		if (originalFilename == null || originalFilename.isBlank()) {
			throw new BusinessException("INVALID_FILENAME", HttpStatus.BAD_REQUEST, "Tên tệp không hợp lệ");
		}
		if (originalFilename.indexOf('\0') >= 0
				|| originalFilename.contains("/")
				|| originalFilename.contains("\\")
				|| originalFilename.contains("..")) {
			throw new BusinessException("INVALID_FILENAME", HttpStatus.BAD_REQUEST, "Tên tệp chứa ký tự không được phép");
		}

		int dotIndex = originalFilename.lastIndexOf('.');
		if (dotIndex <= 0 || dotIndex == originalFilename.length() - 1) {
			throw new BusinessException("INVALID_FILE_TYPE", HttpStatus.BAD_REQUEST, "Chỉ hỗ trợ định dạng ảnh jpg, jpeg, png, webp");
		}

		String extension = originalFilename.substring(dotIndex + 1).toLowerCase(Locale.ROOT);
		if (!ALLOWED_EXTENSIONS.contains(extension)) {
			throw new BusinessException("INVALID_FILE_TYPE", HttpStatus.BAD_REQUEST, "Chỉ hỗ trợ định dạng ảnh jpg, jpeg, png, webp");
		}

		byte[] bytes;
		try {
			bytes = file.getBytes();
		} catch (IOException ex) {
			throw new BusinessException("FILE_READ_ERROR", HttpStatus.BAD_REQUEST, "Không thể đọc dữ liệu tệp hình ảnh");
		}

		if (bytes.length == 0) {
			throw new BusinessException("EMPTY_FILE", HttpStatus.BAD_REQUEST, "Tệp hình ảnh không được để trống");
		}
		if (bytes.length > MAX_FILE_SIZE_BYTES) {
			throw new BusinessException("FILE_TOO_LARGE", HttpStatus.BAD_REQUEST, "Dung lượng ảnh vượt quá giới hạn 5MB");
		}

		if (!matchesMagicBytes(extension, bytes)) {
			throw new BusinessException("INVALID_FILE_CONTENT", HttpStatus.BAD_REQUEST, "Nội dung tệp không khớp với định dạng ảnh hợp lệ");
		}

		return new ValidatedUpload(safeFolder, extension, originalFilename, bytes);
	}

	private static boolean matchesMagicBytes(String extension, byte[] bytes) {
		return switch (extension) {
			case "png" -> bytes.length >= 8
					&& (bytes[0] & 0xFF) == 0x89
					&& bytes[1] == 0x50
					&& bytes[2] == 0x4E
					&& bytes[3] == 0x47
					&& bytes[4] == 0x0D
					&& bytes[5] == 0x0A
					&& bytes[6] == 0x1A
					&& bytes[7] == 0x0A;
			case "jpg", "jpeg" -> bytes.length >= 3
					&& (bytes[0] & 0xFF) == 0xFF
					&& (bytes[1] & 0xFF) == 0xD8
					&& (bytes[2] & 0xFF) == 0xFF;
			case "webp" -> bytes.length >= 12
					&& bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
					&& bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P';
			default -> false;
		};
	}

	record ValidatedUpload(String folder, String extension, String originalFilename, byte[] bytes) {
	}
}
