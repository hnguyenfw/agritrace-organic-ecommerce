package iostar.vn.inventory;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class QrImageTraceTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private QrCodeService qrCodeService;

	@Test
	void uploadValidQrPngDecodesTokenAndReturnsRedirectUrl() throws Exception {
		String token = "AT-QR-UPLOAD-2026";
		byte[] pngBytes = qrCodeService.generateQrPng(token, 280);

		MockMultipartFile file = new MockMultipartFile(
				"file",
				"batch-qr.png",
				MediaType.IMAGE_PNG_VALUE,
				pngBytes
		);

		mockMvc.perform(multipart("/api/trace/decode-qr").file(file).with(csrf()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.qrToken").value(token))
				.andExpect(jsonPath("$.data.redirectUrl").value("/truy-xuat/" + token));
	}

	@Test
	void uploadBlankImageWithoutQrReturns400WithClearMessage() throws Exception {
		BufferedImage blank = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = blank.createGraphics();
		g.setColor(Color.WHITE);
		g.fillRect(0, 0, 200, 200);
		g.dispose();

		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(blank, "PNG", out);

		MockMultipartFile file = new MockMultipartFile(
				"file",
				"blank.png",
				MediaType.IMAGE_PNG_VALUE,
				out.toByteArray()
		);

		mockMvc.perform(multipart("/api/trace/decode-qr").file(file).with(csrf()))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value("QR_NOT_FOUND"));
	}

	@Test
	void uploadUnsupportedFileTypeReturns400() throws Exception {
		MockMultipartFile file = new MockMultipartFile(
				"file",
				"not-an-image.txt",
				MediaType.TEXT_PLAIN_VALUE,
				"hello".getBytes(StandardCharsets.UTF_8)
		);

		mockMvc.perform(multipart("/api/trace/decode-qr").file(file).with(csrf()))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value("UNSUPPORTED_QR_IMAGE_TYPE"));
	}

	@Test
	void extractTraceTokenHandlesFullUrlAndPlainToken() {
		assertThat(qrCodeService.extractTraceToken("http://localhost:8080/truy-xuat/AT-BATCH-01?ref=qr"))
				.isEqualTo("AT-BATCH-01");
		assertThat(qrCodeService.extractTraceToken("AT-BATCH-02"))
				.isEqualTo("AT-BATCH-02");
	}

	@Test
	void traceSearchPageRendersUploadInputWithoutCreatingGuestSession() throws Exception {
		MvcResult result = mockMvc.perform(get("/truy-xuat"))
				.andExpect(status().isOk())
				.andReturn();

		assertThat(result.getRequest().getSession(false)).isNull();
		assertThat(result.getResponse().getContentAsString())
				.contains("id=\"trace-qr-file\"")
				.contains("/api/trace/decode-qr");
	}
}
