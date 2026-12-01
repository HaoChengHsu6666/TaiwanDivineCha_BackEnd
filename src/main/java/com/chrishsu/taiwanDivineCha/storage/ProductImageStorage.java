package com.chrishsu.taiwanDivineCha.storage;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.unit.DataSize;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * 商品圖片上傳的儲存與驗證 (POST /api/admin/products/images)。
 *
 * 驗證順序：非空、大小 (multipart 上限)、宣告的 MIME 為 JPEG / PNG / WebP、
 * 依檔案內容 (不是副檔名) 判斷實際格式、先讀尺寸再解碼 (擋解壓縮炸彈)、以縮小取樣完整解碼一次確認可讀。
 * 檔名一律為 UUID + 依實際格式決定的副檔名，絕不使用原始檔名 (避免路徑穿越)。
 * 檔案存放在 app.upload.dir/products，由 config/WebMvcConfig 以 /uploads/** 公開提供。
 */
@Slf4j
@Service
public class ProductImageStorage {

    public static final String PUBLIC_PREFIX = "/uploads/products/";
    /** 單邊最大像素與總像素 (先讀尺寸再解碼，避免小檔案解碼成巨大圖片耗盡記憶體)。 */
    static final int MAX_SIDE = 10_000;
    static final long MAX_PIXELS = 36_000_000L;
    /** 驗證解碼時縮小到約此寬度即可，不需要整張原尺寸載入記憶體。 */
    private static final int VERIFY_TARGET_SIDE = 1_000;

    /** 允許的宣告 MIME → 格式 (image/jpg、image/pjpeg 為常見的非標準寫法)。 */
    private static final Map<String, String> ALLOWED_MIME = Map.of(
            "image/jpeg", "jpeg", "image/jpg", "jpeg", "image/pjpeg", "jpeg",
            "image/png", "png",
            "image/webp", "webp");
    /** 實際格式 → 儲存的副檔名。 */
    private static final Map<String, String> EXTENSIONS = Map.of("jpeg", "jpg", "png", "png", "webp", "webp");

    private final Path productDir;
    private final DataSize maxFileSize;

    public ProductImageStorage(@Value("${app.upload.dir:./uploads}") String uploadRoot,
                               @Value("${spring.servlet.multipart.max-file-size:5MB}") DataSize maxFileSize) {
        this.productDir = Path.of(uploadRoot).toAbsolutePath().normalize().resolve("products");
        this.maxFileSize = maxFileSize;
        ImageIO.setUseCache(false);  // 資料已在記憶體中，不需寫暫存檔
        ImageIO.scanForPlugins();    // 確保 WebP 外掛 (TwelveMonkeys) 在打包後的類別載入器下也已註冊
    }

    /** @return 公開網址，例如 /uploads/products/3f2c…-….webp */
    public String store(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw badRequest("請選擇要上傳的圖片。");
        }
        if (file.getSize() > maxFileSize.toBytes()) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, tooLargeMessage(maxFileSize));
        }
        String declared = file.getContentType() == null ? ""
                : file.getContentType().split(";")[0].trim().toLowerCase(Locale.ROOT);
        if (!ALLOWED_MIME.containsKey(declared)) {
            throw badRequest("只接受 JPEG、PNG 或 WebP 圖片。");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw badRequest("無法讀取上傳的檔案，請重新上傳。");
        }
        ImageInfo info = inspect(bytes);

        // 副檔名依「實際內容」決定 (例如標成 image/jpeg 的 PNG 存成 .png)；原始檔名完全不使用
        String filename = UUID.randomUUID() + "." + EXTENSIONS.get(info.format());
        Path target = productDir.resolve(filename).normalize();
        if (!productDir.equals(target.getParent())) {
            throw new IllegalStateException("Resolved upload path escaped the upload directory");
        }
        try {
            Files.createDirectories(productDir);
            Files.write(target, bytes, StandardOpenOption.CREATE_NEW);
        } catch (IOException e) {
            log.error("Failed to save product image {}", filename, e);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "圖片儲存失敗，請稍後再試。");
        }
        log.info("Product image uploaded: {} ({}x{}, {} bytes)", filename, info.width(), info.height(), bytes.length);
        return PUBLIC_PREFIX + filename;
    }

    record ImageInfo(String format, int width, int height) {
    }

    /** 依檔案內容判斷格式並確認可完整解碼。不支援或不是圖片 → 400。 */
    static ImageInfo inspect(byte[] bytes) {
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            if (input == null) {
                throw notAnImage();
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw notAnImage();
            }
            ImageReader reader = readers.next();
            try {
                String format = normalizeFormat(reader.getFormatName());
                if (format == null) {
                    throw badRequest("只接受 JPEG、PNG 或 WebP 圖片。"); // 例如改名成 .png 的 GIF / BMP
                }
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width <= 0 || height <= 0) {
                    throw notAnImage();
                }
                if (width > MAX_SIDE || height > MAX_SIDE || (long) width * height > MAX_PIXELS) {
                    throw badRequest("圖片尺寸過大，請上傳長寬各 10000 像素、總計 3600 萬像素以內的圖片。");
                }
                // 完整解碼一次 (縮小取樣以節省記憶體)，確認不是只有檔頭像圖片的壞檔
                ImageReadParam param = reader.getDefaultReadParam();
                int step = Math.max(1, Math.max(width, height) / VERIFY_TARGET_SIDE);
                param.setSourceSubsampling(step, step, 0, 0);
                if (reader.read(0, param) == null) {
                    throw notAnImage();
                }
                return new ImageInfo(format, width, height);
            } finally {
                reader.dispose();
            }
        } catch (ResponseStatusException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            throw notAnImage(); // 壞檔、截斷的檔案等
        }
    }

    private static String normalizeFormat(String formatName) {
        return switch (formatName == null ? "" : formatName.toLowerCase(Locale.ROOT)) {
            case "jpeg", "jpg" -> "jpeg";
            case "png" -> "png";
            case "webp" -> "webp";
            default -> null;
        };
    }

    public static String tooLargeMessage(DataSize limit) {
        return "檔案太大，請上傳 " + limit.toMegabytes() + " MB 以內的圖片。";
    }

    private static ResponseStatusException notAnImage() {
        return badRequest("檔案不是有效的圖片，請上傳 JPEG、PNG 或 WebP 圖片。");
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
