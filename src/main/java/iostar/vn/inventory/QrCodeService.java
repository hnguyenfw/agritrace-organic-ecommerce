package iostar.vn.inventory;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import iostar.vn.common.BusinessException;
import iostar.vn.config.HybridProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class QrCodeService {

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
		if (sizePx < 64 || sizePx > 2048) {
			throw new BusinessException("INVALID_QR_SIZE", HttpStatus.BAD_REQUEST,
					"Kích thước mã QR phải trong khoảng 64 đến 2048 pixel");
		}
		String content = buildTraceUrl(qrToken);
		Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
		hints.put(EncodeHintType.CHARACTER_SET, StandardCharsets.UTF_8.name());
		hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
		hints.put(EncodeHintType.MARGIN, 1);

		try {
			QRCodeWriter writer = new QRCodeWriter();
			BitMatrix matrix = writer.encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints);
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			MatrixToImageWriter.writeToStream(matrix, "PNG", out);
			return out.toByteArray();
		} catch (WriterException | IOException ex) {
			throw new BusinessException("QR_GENERATION_FAILED", HttpStatus.INTERNAL_SERVER_ERROR,
					"Không thể tạo ảnh mã QR: " + ex.getMessage());
		}
	}
}
