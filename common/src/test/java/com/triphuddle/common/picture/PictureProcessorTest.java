package com.triphuddle.common.picture;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.nio.ByteOrder;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Pictures are drawn again as JPEGs: cropped or fitted, upright, and without anything of the original's EXIF.
 */
class PictureProcessorTest {

    @Test
    void aPhoneJpegLosesItsExifAndGpsAndIsTurnedUpright() {
        byte[] photo = Pictures.phoneJpeg(400, 200, 6, ByteOrder.BIG_ENDIAN);
        assertThat(Pictures.containsExif(photo)).isTrue();

        byte[] fitted = PictureProcessor.fitted(photo, 1600);

        assertThat(Pictures.containsExif(fitted)).isFalse();
        BufferedImage upright = Pictures.read(fitted);
        assertThat(upright.getWidth()).isEqualTo(200);
        assertThat(upright.getHeight()).isEqualTo(400);
        // Turned a quarter clockwise: the red left half is now the top.
        assertThat(isRed(upright.getRGB(100, 20))).isTrue();
        assertThat(isRed(upright.getRGB(100, 380))).isFalse();
    }

    @ParameterizedTest(name = "orientation {0} gives {1}×{2}")
    @CsvSource({"1, 400, 200", "2, 400, 200", "3, 400, 200", "4, 400, 200", "5, 200, 400", "6, 200, 400",
            "7, 200, 400", "8, 200, 400", "9, 400, 200"})
    void eachOrientationIsApplied(int orientation, int width, int height) {
        BufferedImage image = Pictures.read(PictureProcessor.fitted(
                Pictures.phoneJpeg(400, 200, orientation, ByteOrder.LITTLE_ENDIAN), 1600));

        assertThat(image.getWidth()).isEqualTo(width);
        assertThat(image.getHeight()).isEqualTo(height);
    }

    @Test
    void squaresAreCroppedFromTheCentreAndNeverDrawnLargerThanTheOriginal() {
        List<byte[]> squares = PictureProcessor.squares(Pictures.image("png", 900, 300), 128, 512);

        assertThat(squares).hasSize(2);
        assertThat(Pictures.read(squares.get(0)).getWidth()).isEqualTo(128);
        assertThat(Pictures.read(squares.get(0)).getHeight()).isEqualTo(128);
        assertThat(Pictures.read(squares.get(1)).getWidth()).as("not upscaled past 300").isEqualTo(300);
    }

    @Test
    void aLargePictureIsFittedToItsLongestSideKeepingItsProportions() {
        BufferedImage cover = Pictures.read(PictureProcessor.fitted(Pictures.image("jpg", 4000, 1000), 1600));

        assertThat(cover.getWidth()).isEqualTo(1600);
        assertThat(cover.getHeight()).isEqualTo(400);
    }

    @Test
    void aWebpPictureIsRead() {
        assertThat(Pictures.read(PictureProcessor.squares(Pictures.WEBP, 128).get(0)).getWidth()).isOne();
    }

    @Test
    void whatIsNotAPictureOrIsBrokenIsRefused() {
        assertThatThrownBy(() -> PictureProcessor.fitted("not a picture".getBytes(), 10))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("JPEG, PNG or WebP");
        byte[] jpeg = Pictures.image("jpg", 50, 50);
        byte[] cut = java.util.Arrays.copyOf(jpeg, 40);
        assertThatThrownBy(() -> PictureProcessor.fitted(cut, 10)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void aPictureTooLargeToDecodeIsRefusedBeforeDecoding() {
        // A PNG header claiming 10,000 × 10,000 pixels: refused from its size alone.
        byte[] png = Pictures.image("png", 2, 2);
        java.nio.ByteBuffer.wrap(png, 16, 8).putInt(10_000).putInt(10_000);

        assertThatThrownBy(() -> PictureProcessor.fitted(png, 10)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("pixels");
    }

    private static boolean isRed(int rgb) {
        Color color = new Color(rgb);
        return color.getRed() > 200 && color.getBlue() < 60;
    }
}
