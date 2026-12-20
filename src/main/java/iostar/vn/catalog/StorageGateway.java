package iostar.vn.catalog;

import org.springframework.web.multipart.MultipartFile;

public interface StorageGateway {

	String upload(MultipartFile file, String folder);
}
