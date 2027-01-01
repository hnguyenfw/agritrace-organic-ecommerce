package iostar.vn.inventory;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.EncodeHintType;
import com.google.zxing.LuminanceSource;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.NotFoundException;
import com.google.zxing.Result;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.common.GlobalHistogramBinarizer;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import iostar.vn.common.BusinessException;
import iostar.vn.config.HybridProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.util.UriUtils;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class QrCodeService {

	private static final long MAX_QR_IMAGE_BYTES = 5L * 1024 * 1024;
	private static final int MAX_DECODE_DIMENSION = 1200;
	private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of(
			"image/png",
			"image/jpeg",
			"image/jpg"
	);

	private final HybridProperties hybridProperties;

	public String buildTraceUrl(String qrToken) {
		if (qrToken == null || qrToken.isBlank()) {
			throw new BusinessException("INVALID_QR_TOKEN", HttpStatus.BAD_REQUEST, "Mã QR không được để trống");
		}
		String base = hybridProperties.getBaseUrl();
		if (base == null || base.isBlank()) {
			base = "http://localhost:8080";
		}
		String normalizedBase = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
		return normalizedBase + "/truy-xuat/" + qrToken.trim();
	}

	public byte[] generateQrPng(String qrToken, int sizePx) {
		return generateRawQrPng(buildTraceUrl(qrToken), sizePx);
	}

	public byte[] generateRawQrPng(String content, int sizePx) {
		if (content == null || content.isBlank()) {
			throw new BusinessException("INVALID_QR_CONTENT", HttpStatus.BAD_REQUEST,
					"Nội dung mã QR không được để trống");
		}
		if (sizePx < 64 || sizePx > 2048) {
			throw new BusinessException("INVALID_QR_SIZE", HttpStatus.BAD_REQUEST,
					"Kích thước mã QR phải trong khoảng 64 đến 2048 pixel");
		}
		Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
		hints.put(EncodeHintType.CHARACTER_SET, StandardCharsets.UTF_8.name());
		hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
		hints.put(EncodeHintType.MARGIN, 1);

		try {
			QRCodeWriter writer = new QRCodeWriter();
			BitMatrix matrix = writer.encode(content.trim(), BarcodeFormat.QR_CODE, sizePx, sizePx, hints);
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			MatrixToImageWriter.writeToStream(matrix, "PNG", out);
			return out.toByteArray();
		} catch (WriterException | IOException ex) {
			throw new BusinessException("QR_GENERATION_FAILED", HttpStatus.INTERNAL_SERVER_ERROR,
					"Không thể tạo ảnh mã QR: " + ex.getMessage());
		}
	}

	public String decodeQrToken(MultipartFile file) {
		if (file == null || file.isEmpty()) {
			throw new BusinessException("EMPTY_QR_IMAGE", HttpStatus.BAD_REQUEST,
					"Vui lòng chọn một ảnh mã QR để quét.");
		}
		if (file.getSize() > MAX_QR_IMAGE_BYTES) {
			throw new BusinessException("QR_IMAGE_TOO_LARGE", HttpStatus.BAD_REQUEST,
					"Ảnh tải lên vượt quá giới hạn 5MB.");
		}
		String contentType = file.getContentType();
		if (contentType != null && !contentType.isBlank()) {
			String normalized = contentType.toLowerCase(Locale.ROOT);
			if (!ALLOWED_CONTENT_TYPES.contains(normalized)) {
				throw new BusinessException("UNSUPPORTED_QR_IMAGE_TYPE", HttpStatus.BAD_REQUEST,
						"Chỉ hỗ trợ định dạng ảnh PNG hoặc JPG.");
			}
		}

		BufferedImage image;
		try (InputStream in = file.getInputStream()) {
			image = ImageIO.read(in);
		} catch (IOException ex) {
			throw new BusinessException("UNREADABLE_QR_IMAGE", HttpStatus.BAD_REQUEST,
					"Không thể đọc file ảnh tải lên. Vui lòng thử ảnh khác.");
		}
		if (image == null) {
			throw new BusinessException("INVALID_QR_IMAGE", HttpStatus.BAD_REQUEST,
					"File tải lên không phải ảnh PNG/JPG hợp lệ.");
		}

		String rawText = tryDecodeWithFallback(image);
		if (rawText == null || rawText.isBlank()) {
			throw new BusinessException("QR_NOT_FOUND", HttpStatus.BAD_REQUEST,
					"Không nhận diện được mã QR trong ảnh. Vui lòng chọn ảnh rõ nét hơn hoặc nhập mã lô thủ công.");
		}

		String token = extractTraceToken(rawText);
		if (token == null || token.isBlank()) {
			throw new BusinessException("INVALID_QR_CONTENT", HttpStatus.BAD_REQUEST,
					"Nội dung mã QR không chứa mã truy xuất hợp lệ.");
		}
		return token;
	}

	private String tryDecodeWithFallback(BufferedImage image) {
		String decoded = decodeBufferedImage(image);
		if (decoded != null) {
			return decoded;
		}
		int maxSide = Math.max(image.getWidth(), image.getHeight());
		if (maxSide > MAX_DECODE_DIMENSION) {
			BufferedImage resized = resizeImage(image, MAX_DECODE_DIMENSION);
			return decodeBufferedImage(resized);
		}
		return null;
	}

	private String decodeBufferedImage(BufferedImage image) {
		Map<DecodeHintType, Object> hints = new EnumMap<>(DecodeHintType.class);
		hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
		hints.put(DecodeHintType.POSSIBLE_FORMATS, List.of(BarcodeFormat.QR_CODE));
		hints.put(DecodeHintType.CHARACTER_SET, StandardCharsets.UTF_8.name());

		LuminanceSource source = new BufferedImageLuminanceSource(image);
		MultiFormatReader reader = new MultiFormatReader();

		try {
			Result result = reader.decode(new BinaryBitmap(new HybridBinarizer(source)), hints);
			return result.getText();
		} catch (NotFoundException ignored) {
			// Fallback to GlobalHistogramBinarizer for low-contrast photos
		}

		try {
			Result result = reader.decode(new BinaryBitmap(new GlobalHistogramBinarizer(source)), hints);
			return result.getText();
		} catch (NotFoundException ignored) {
			return null;
		}
	}

	private BufferedImage resizeImage(BufferedImage source, int maxSide) {
		int width = source.getWidth();
		int height = source.getHeight();
		double scale = (double) maxSide / Math.max(width, height);
		int targetW = Math.max(1, (int) Math.round(width * scale));
		int targetH = Math.max(1, (int) Math.round(height * scale));

		BufferedImage resized = new BufferedImage(targetW, targetH, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = resized.createGraphics();
		try {
			g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
			g.drawImage(source, 0, 0, targetW, targetH, null);
		} finally {
			g.dispose();
		}
		return resized;
	}

	String extractTraceToken(String rawText) {
		String trimmed = rawText.trim();
		String marker = "/truy-xuat/";
		int idx = trimmed.indexOf(marker);
		if (idx >= 0) {
			String tail = trimmed.substring(idx + marker.length());
			int queryPos = tail.indexOf('?');
			if (queryPos >= 0) {
				tail = tail.substring(0, queryPos);
			}
			int hashPos = tail.indexOf('#');
			if (hashPos >= 0) {
				tail = tail.substring(0, hashPos);
			}
			int slashPos = tail.indexOf('/');
			if (slashPos >= 0) {
				tail = tail.substring(0, slashPos);
			}
			if (tail.isBlank()) {
				return null;
			}
			return UriUtils.decode(tail.trim(), StandardCharsets.UTF_8);
		}
		return trimmed;
	}
}
