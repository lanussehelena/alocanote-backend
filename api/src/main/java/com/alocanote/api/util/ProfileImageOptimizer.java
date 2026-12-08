package com.alocanote.api.util;

import com.alocanote.api.exception.BusinessException;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.Iterator;
import java.util.Locale;

/**
 * Otimiza e limita o tamanho de fotos de perfil em Base64/Data URI para evitar
 * estouro da cota do localStorage (~5 MB) no navegador e payloads excessivos na API.
 */
public final class ProfileImageOptimizer {

    /**
     * Limite alvo (em caracteres) para a Data URI resultante (~200 KB).
     * Mantém folga mesmo quando o cliente Web persiste os dados do usuário no localStorage.
     */
    public static final int MAX_DATA_URI_LENGTH = 200_000;

    /**
     * Imagens Base64 já abaixo deste tamanho são preservadas sem recompressão.
     */
    public static final int SKIP_COMPRESSION_THRESHOLD = 120_000;

    /**
     * Dimensão máxima padrão (largura/altura em pixels) para foto de perfil.
     */
    public static final int MAX_DIMENSION = 400;

    private static final int[] DIMENSION_STEPS = { MAX_DIMENSION, 256, 160 };
    private static final float[] QUALITY_STEPS = { 0.80f, 0.65f, 0.50f, 0.35f };
    private static final String JPEG_DATA_URI_PREFIX = "data:image/jpeg;base64,";

    private ProfileImageOptimizer() {
    }

    /**
     * Otimiza uma URL ou Data URI Base64 de foto de perfil ao salvar no banco.
     * Rejeita imagens que excedam o limite e não possam ser comprimidas.
     */
    public static String optimizeForSave(String rawProfilePicture) {
        if (rawProfilePicture == null) {
            return null;
        }

        String trimmed = rawProfilePicture.trim();
        if (trimmed.isEmpty()) {
            return "";
        }

        // URLs externas (ex.: Google/Firebase Storage) não precisam de recompressão
        if (isExternalUrl(trimmed)) {
            if (trimmed.length() > MAX_DATA_URI_LENGTH) {
                throw new BusinessException("A URL da foto de perfil excede o tamanho máximo permitido.");
            }
            return trimmed;
        }

        // Imagens Base64 já leves são mantidas intactas
        if (trimmed.length() <= SKIP_COMPRESSION_THRESHOLD) {
            return trimmed;
        }

        String compressed = tryCompressBase64Image(trimmed);
        if (compressed != null && compressed.length() <= MAX_DATA_URI_LENGTH) {
            return compressed;
        }

        throw new BusinessException(
                "A foto de perfil é muito grande ou está em um formato não suportado. " +
                "Envie uma imagem JPEG ou PNG menor."
        );
    }

    /**
     * Versão tolerante para saneamento de registros legados já gravados no banco.
     * Se a imagem já estiver dentro do limite, retorna inalterada.
     * Se exceder o limite, tenta comprimir; caso não seja possível decodificar, retorna null.
     */
    public static String optimizeLegacyForMigration(String rawProfilePicture) {
        if (rawProfilePicture == null || rawProfilePicture.isBlank()) {
            return rawProfilePicture;
        }

        String trimmed = rawProfilePicture.trim();
        if (isExternalUrl(trimmed) || trimmed.length() <= MAX_DATA_URI_LENGTH) {
            return trimmed;
        }

        String compressed = tryCompressBase64Image(trimmed);
        if (compressed != null && compressed.length() <= MAX_DATA_URI_LENGTH) {
            return compressed;
        }

        return null;
    }

    public static boolean needsOptimization(String profilePicture) {
        if (profilePicture == null || profilePicture.isBlank()) {
            return false;
        }
        String trimmed = profilePicture.trim();
        return !isExternalUrl(trimmed) && trimmed.length() > MAX_DATA_URI_LENGTH;
    }

    private static boolean isExternalUrl(String value) {
        String lower = value.toLowerCase(Locale.ROOT);
        return lower.startsWith("http://") || lower.startsWith("https://");
    }

    private static String tryCompressBase64Image(String input) {
        byte[] imageBytes = decodeBase64Payload(input);
        if (imageBytes == null || imageBytes.length == 0) {
            return null;
        }

        try {
            BufferedImage source = readSubsampledImage(imageBytes, MAX_DIMENSION * 2);
            if (source == null) {
                return null;
            }

            for (int maxDim : DIMENSION_STEPS) {
                BufferedImage resized = resizeToRgb(source, maxDim);
                for (float quality : QUALITY_STEPS) {
                    byte[] jpegBytes = encodeJpeg(resized, quality);
                    String dataUri = JPEG_DATA_URI_PREFIX + Base64.getEncoder().encodeToString(jpegBytes);
                    if (dataUri.length() <= MAX_DATA_URI_LENGTH) {
                        return dataUri;
                    }
                }
            }
            return null;
        } catch (Exception ex) {
            return null;
        }
    }

    private static byte[] decodeBase64Payload(String input) {
        String base64Part = input;
        if (input.startsWith("data:")) {
            int commaIndex = input.indexOf(',');
            if (commaIndex < 0) {
                return null;
            }
            String metadata = input.substring(0, commaIndex).toLowerCase(Locale.ROOT);
            if (!metadata.contains(";base64")) {
                return null;
            }
            base64Part = input.substring(commaIndex + 1);
        }

        try {
            return Base64.getMimeDecoder().decode(base64Part);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    /**
     * Lê a imagem aplicando subsampling quando as dimensões originais são muito altas,
     * reduzindo drasticamente o pico de memória RAM (crítico em containers de 512 MB).
     */
    private static BufferedImage readSubsampledImage(byte[] imageBytes, int targetMaxSide) throws IOException {
        try (ImageInputStream iis = ImageIO.createImageInputStream(new ByteArrayInputStream(imageBytes))) {
            if (iis == null) {
                return null;
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(iis);
            if (!readers.hasNext()) {
                return null;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(iis, true, true);
                int origWidth = reader.getWidth(0);
                int origHeight = reader.getHeight(0);
                int maxOriginal = Math.max(origWidth, origHeight);

                ImageReadParam param = reader.getDefaultReadParam();
                if (maxOriginal > targetMaxSide && targetMaxSide > 0) {
                    int subsample = Math.max(1, maxOriginal / targetMaxSide);
                    param.setSourceSubsampling(subsample, subsample, 0, 0);
                }
                return reader.read(0, param);
            } finally {
                reader.dispose();
            }
        }
    }

    private static BufferedImage resizeToRgb(BufferedImage source, int maxDimension) {
        int srcWidth = source.getWidth();
        int srcHeight = source.getHeight();

        int targetWidth = srcWidth;
        int targetHeight = srcHeight;

        if (srcWidth > maxDimension || srcHeight > maxDimension) {
            double scale = Math.min((double) maxDimension / srcWidth, (double) maxDimension / srcHeight);
            targetWidth = Math.max(1, (int) Math.round(srcWidth * scale));
            targetHeight = Math.max(1, (int) Math.round(srcHeight * scale));
        }

        BufferedImage output = new BufferedImage(targetWidth, targetHeight, BufferedImage.TYPE_INT_RGB);
        Graphics2D g2d = output.createGraphics();
        try {
            g2d.setColor(Color.WHITE);
            g2d.fillRect(0, 0, targetWidth, targetHeight);
            g2d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g2d.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2d.drawImage(source, 0, 0, targetWidth, targetHeight, null);
        } finally {
            g2d.dispose();
        }
        return output;
    }

    private static byte[] encodeJpeg(BufferedImage image, float quality) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpg");
        if (!writers.hasNext()) {
            ImageIO.write(image, "jpg", baos);
            return baos.toByteArray();
        }

        ImageWriter writer = writers.next();
        try (MemoryCacheImageOutputStream out = new MemoryCacheImageOutputStream(baos)) {
            writer.setOutput(out);
            ImageWriteParam param = writer.getDefaultWriteParam();
            if (param.canWriteCompressed()) {
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionQuality(quality);
            }
            writer.write(null, new IIOImage(image, null, null), param);
        } finally {
            writer.dispose();
        }
        return baos.toByteArray();
    }
}
