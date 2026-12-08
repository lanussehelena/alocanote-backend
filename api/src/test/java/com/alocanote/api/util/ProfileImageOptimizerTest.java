package com.alocanote.api.util;

import com.alocanote.api.exception.BusinessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class ProfileImageOptimizerTest {

    @Test
    @DisplayName("Deve preservar URLs externas e valores vazios/nulos sem alteração")
    void shouldPreserveExternalUrlsAndEmptyValues() {
        assertNull(ProfileImageOptimizer.optimizeForSave(null));
        assertEquals("", ProfileImageOptimizer.optimizeForSave("   "));

        String googlePhoto = "https://lh3.googleusercontent.com/a/example-photo=s96-c";
        assertEquals(googlePhoto, ProfileImageOptimizer.optimizeForSave("  " + googlePhoto + "  "));
    }

    @Test
    @DisplayName("Deve preservar Data URI pequena sem recompressão desnecessária")
    void shouldPreserveSmallBase64Image() throws IOException {
        String smallPng = createNoisyImageDataUri(64, 64, "png");
        assertTrue(smallPng.length() < ProfileImageOptimizer.SKIP_COMPRESSION_THRESHOLD);

        String result = ProfileImageOptimizer.optimizeForSave(smallPng);
        assertEquals(smallPng, result);
    }

    @Test
    @DisplayName("Deve redimensionar e comprimir imagem Base64 grande para caber no limite seguro do localStorage")
    void shouldCompressLargeBase64Image() throws IOException {
        String largePng = createNoisyImageDataUri(1200, 900, "png");
        assertTrue(largePng.length() > ProfileImageOptimizer.MAX_DATA_URI_LENGTH,
                "Imagem de teste deve começar acima do limite: " + largePng.length());

        String optimized = ProfileImageOptimizer.optimizeForSave(largePng);

        assertNotNull(optimized);
        assertTrue(optimized.startsWith("data:image/jpeg;base64,"));
        assertTrue(optimized.length() <= ProfileImageOptimizer.MAX_DATA_URI_LENGTH,
                "Imagem otimizada excedeu o limite: " + optimized.length());

        byte[] decoded = Base64.getDecoder().decode(optimized.substring("data:image/jpeg;base64,".length()));
        BufferedImage resultImage = ImageIO.read(new ByteArrayInputStream(decoded));
        assertNotNull(resultImage);
        assertTrue(resultImage.getWidth() <= ProfileImageOptimizer.MAX_DIMENSION);
        assertTrue(resultImage.getHeight() <= ProfileImageOptimizer.MAX_DIMENSION);
    }

    @Test
    @DisplayName("Deve rejeitar payload Base64 gigante e inválido ao salvar, e limpar na migração legada")
    void shouldRejectOversizedInvalidPayload() {
        String invalidHuge = "data:image/jpeg;base64," + "A".repeat(ProfileImageOptimizer.MAX_DATA_URI_LENGTH + 50_000);

        assertThrows(BusinessException.class, () -> ProfileImageOptimizer.optimizeForSave(invalidHuge));
        assertNull(ProfileImageOptimizer.optimizeLegacyForMigration(invalidHuge));
    }

    private String createNoisyImageDataUri(int width, int height, String format) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Random random = new Random(42);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int rgb = (random.nextInt(256) << 16) | (random.nextInt(256) << 8) | random.nextInt(256);
                image.setRGB(x, y, rgb);
            }
        }
        Graphics2D g2d = image.createGraphics();
        g2d.setColor(Color.BLUE);
        g2d.fillOval(width / 4, height / 4, width / 2, height / 2);
        g2d.dispose();

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(image, format, baos);
        return "data:image/" + format + ";base64," + Base64.getEncoder().encodeToString(baos.toByteArray());
    }
}
